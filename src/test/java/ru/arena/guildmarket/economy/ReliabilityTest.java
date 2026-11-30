package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.MarketStore;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class ReliabilityTest {
    private static final String W="minecraft:wheat";
    private MarketEngine fresh(){return new MarketEngine(new MarketConfig(),new MarketState());}
    private static ArrayList<Integer> copy(List<Integer> inventory){return new ArrayList<>(inventory);}
    @Test void commitPublishesNewEngineAndExactlyOneInventoryTransfer() throws Exception {
        var current=fresh();current.account("a");var live=new ArrayList<>(List.of(16));var writes=new AtomicInteger();
        var outcome=MarketTransactions.execute(current,0,()->copy(live),ReliabilityTest::copy,(staged,inventory)->{
            inventory.set(0,0);return staged.sellVendor("a",W,16);
        },inventory->{live.clear();live.addAll(inventory);},state->writes.incrementAndGet());
        assertEquals(0,live.getFirst());assertEquals(1,writes.get());
        assertEquals(50_000,current.account("a").cash);assertEquals(0,current.state.revision);
        assertEquals(1,outcome.engine().state.revision);assertEquals(50_000+outcome.result(),outcome.engine().account("a").cash);
    }
    @Test void rejectedMutationDoesNotTouchLiveStateOrInventory() {
        var e=fresh();var live=new ArrayList<>(List.of(16));var apply=new AtomicInteger();
        assertThrows(IllegalArgumentException.class,()->MarketTransactions.execute(e,0,()->copy(live),ReliabilityTest::copy,(s,i)->{
            i.set(0,0);s.account("a").cash=1;throw new IllegalArgumentException("rejected");
        },i->apply.incrementAndGet(),s->fail("must not save")));
        assertEquals(0,apply.get());assertEquals(16,live.getFirst());assertTrue(e.state.accounts.isEmpty());
    }
    @Test void ioFailureRestoresInventoryAndDoesNotPublishMoney() {
        var e=fresh();e.account("a");var live=new ArrayList<>(List.of(16));
        assertThrows(IOException.class,()->MarketTransactions.execute(e,0,()->copy(live),ReliabilityTest::copy,(s,i)->{
            i.set(0,0);return s.sellVendor("a",W,16);
        },i->{live.clear();live.addAll(i);},s->{throw new IOException("disk full");}));
        assertEquals(16,live.getFirst());assertEquals(50_000,e.account("a").cash);assertEquals(0,e.state.revision);
    }
    @Test void partialInventoryApplyIsRolledBackBeforeAnySave() {
        var e=fresh();var live=new ArrayList<>(List.of(16));var applies=new AtomicInteger();
        assertThrows(IllegalStateException.class,()->MarketTransactions.execute(e,0,()->copy(live),ReliabilityTest::copy,(s,i)->{i.set(0,0);return 1;},i->{
            live.set(0,i.getFirst());if(applies.incrementAndGet()==1)throw new IllegalStateException("partial apply");
        },s->fail("must not save")));
        assertEquals(16,live.getFirst());assertEquals(2,applies.get());
    }
    @Test void failedRestoreIsFatalNotAnOrdinaryRejectedTrade() {
        var e=fresh();
        Exception ex=assertThrows(IllegalStateException.class,()->MarketTransactions.execute(e,0,()->new ArrayList<>(List.of(1)),ReliabilityTest::copy,(s,i)->1,i->{throw new IllegalArgumentException("apply fails");},s->{}));
        assertTrue(ex.getMessage().contains("восстановить"));assertEquals(1,ex.getCause().getSuppressed().length);
    }
    @Test void replayOfCommittedRevisionCannotApplyOrDebitTwice() throws Exception {
        var e=fresh();e.account("a");var inv=new ArrayList<>(List.of(4));
        var result=MarketTransactions.execute(e,0,()->copy(inv),ReliabilityTest::copy,(s,i)->{i.set(0,i.getFirst()-1);return s.sellVendor("a",W,1);},i->{inv.clear();inv.addAll(i);},s->{});
        assertThrows(IllegalArgumentException.class,()->MarketTransactions.execute(result.engine(),0,()->{fail("stale request must not even capture");return copy(inv);},ReliabilityTest::copy,(s,i)->1,i->fail(),s->fail()));
        assertEquals(3,inv.getFirst());assertEquals(1,result.engine().state.revision);
    }
    @Test void marketHourInvalidatesEarlierQuote() {
        var e=fresh();e.advanceHour();
        assertThrows(IllegalArgumentException.class,()->MarketTransactions.execute(e,0,()->List.of(1),ArrayList::new,(s,i)->1,i->fail(),s->fail()));
    }
    @Test void persistentRevisionSurvivesReloadAndBlocksReplay() throws Exception {
        var e=fresh();e.state.revision=42;
        var restored=new MarketEngine(e.config,MarketStore.GSON.fromJson(MarketStore.GSON.toJson(e.state),MarketState.class));
        assertThrows(IllegalArgumentException.class,()->MarketTransactions.execute(restored,41,()->List.of(1),ArrayList::new,(s,i)->1,i->fail(),s->fail()));
    }
    @Test void noPartOfOriginalEngineIsMutatedByStaging() throws Exception {
        var e=fresh();e.account("a");var before=MarketStore.GSON.toJson(e.state);
        MarketTransactions.execute(e,0,()->List.of(1),ArrayList::new,(s,i)->{s.quote(W).history.set(0,999L);s.account("a").mailbox.put(W,4);s.list("a",W,1,100);return 1;},i->{},s->{});
        assertEquals(before,MarketStore.GSON.toJson(e.state));
    }

    @Test void failedBuyDoesNotLoseMoneyStockOrCreateMail() {
        var e=fresh();e.account("a");var offer=e.state.offers.stream().filter(o->o.item.equals(W)).findFirst().orElseThrow();
        int count=offer.count;long cash=e.account("a").cash;
        assertThrows(IOException.class,()->MarketTransactions.execute(e,0,()->List.of(0),ArrayList::new,(staged,inventory)->{
            staged.buy("a",offer.id,1);return 1;
        },inventory->{},state->{throw new IOException("publish failed");}));
        assertEquals(cash,e.account("a").cash);assertEquals(count,offer.count);assertTrue(e.account("a").mailbox.isEmpty());
    }
    @Test void failedCancelKeepsEscrowAndDoesNotCreateReturnMail() {
        var e=fresh();var order=e.list("a",W,16,120);
        assertThrows(IOException.class,()->MarketTransactions.execute(e,0,()->List.of(0),ArrayList::new,(staged,inventory)->{
            staged.cancel("a",order.id);return 1;
        },inventory->{},state->{throw new IOException("publish failed");}));
        assertEquals(16,e.state.orders.getFirst().count);assertTrue(e.account("a").mailbox.isEmpty());
    }
    @Test void failedMailClaimRestoresInventoryWithoutAcknowledgingDelivery() {
        var e=fresh();e.account("a").mailbox.put(W,16);var live=new ArrayList<>(List.of(0));
        assertThrows(IOException.class,()->MarketTransactions.execute(e,0,()->copy(live),ReliabilityTest::copy,(staged,inventory)->{
            inventory.set(0,16);staged.acknowledgeMail("a",W,16);return 16;
        },inventory->{live.clear();live.addAll(inventory);},state->{throw new IOException("publish failed");}));
        assertEquals(0,live.getFirst());assertEquals(16,e.account("a").mailbox.get(W));
    }
}
