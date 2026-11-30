package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.arena.guildmarket.*;
import java.nio.file.Path;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MailRelistTest {
    static final String W="minecraft:wheat";
    @TempDir Path dir;
    MarketEngine fresh(){var c=new MarketConfig();c.npcBuyers=false;c.orderLifetimeHours=1;var e=new MarketEngine(c,new MarketState());e.account("a").mailbox.put(W,40);return e;}
    MarketTransactions.Outcome<MarketState.Order> commit(MarketEngine e,long revision,int count,long price,MarketTransactions.Persistence save)throws Exception{
        return MarketTransactions.execute(e,revision,()->List.of(3,4),ArrayList::new,(s,inventory)->s.listFromMail("a",W,count,price),inventory->assertEquals(List.of(3,4),inventory),save);
    }
    @Test void relistUsesMailNotInventoryAndChargesNormalFee()throws Exception{var e=fresh();long cash=e.account("a").cash;var r=commit(e,0,16,120,s->{});assertEquals(24,r.engine().account("a").mailbox.get(W));assertEquals(cash-e.fee(16*120),r.engine().account("a").cash);assertEquals(16,r.result().count);assertEquals(1,r.engine().state.revision);assertEquals(40,e.account("a").mailbox.get(W));}
    @Test void relistAllRemovesEmptyMailEntry()throws Exception{var r=commit(fresh(),0,40,120,s->{});assertFalse(r.engine().account("a").mailbox.containsKey(W));}
    @Test void failedSaveDoesNotConsumeMailOrFeeOrPublishLot(){var e=fresh();String before=MarketStore.GSON.toJson(e.state);assertThrows(IOException.class,()->commit(e,0,16,120,s->{throw new IOException("disk full");}));assertEquals(before,MarketStore.GSON.toJson(e.state));}
    @Test void staleRelistCannotRunTwice()throws Exception{var e=commit(fresh(),0,16,120,s->{}).engine();assertThrows(IllegalArgumentException.class,()->commit(e,0,16,120,s->fail()));assertEquals(24,e.account("a").mailbox.get(W));assertEquals(1,e.state.orders.size());}
    @Test void invalidCountPriceAndMissingMailAreRejectedBeforeChanges(){for(int count:new int[]{0,-1,41,65}){var e=fresh();String before=MarketStore.GSON.toJson(e.state);assertThrows(IllegalArgumentException.class,()->commit(e,0,count,120,s->fail()));assertEquals(before,MarketStore.GSON.toJson(e.state));}for(long price:new long[]{0,-1,2401})assertThrows(IllegalArgumentException.class,()->commit(fresh(),0,1,price,s->fail()));}
    @Test void lotLimitAndInsufficientFeeStillApply(){var e=fresh();for(int i=0;i<e.config.maxOrders;i++)e.list("a",W,1,100);assertThrows(IllegalArgumentException.class,()->commit(e,0,1,120,s->fail()));var poor=fresh();poor.account("a").cash=0;assertThrows(IllegalArgumentException.class,()->commit(poor,0,1,120,s->fail()));assertEquals(40,poor.account("a").mailbox.get(W));}
    @Test void cannotSpendAnotherOwnersMail(){var e=fresh();assertThrows(IllegalArgumentException.class,()->MarketTransactions.execute(e,0,()->List.of(0),ArrayList::new,(s,i)->s.listFromMail("b",W,1,120),i->fail(),s->fail()));assertFalse(e.state.accounts.containsKey("b"));assertEquals(40,e.account("a").mailbox.get(W));}
    @Test void cancelRelistExpireCycleConservesGoodsButChargesEachListing()throws Exception{var e=fresh();long cash=e.account("a").cash;for(int i=0;i<20;i++){var out=commit(e,e.state.revision,16,120,s->{});e=out.engine();if(i%2==0)e.cancel("a",out.result().id);else e.advanceHour();assertTrue(e.state.orders.isEmpty());assertEquals(40,e.account("a").mailbox.get(W));e.drainReturns();}assertEquals(cash-20*e.fee(16*120),e.account("a").cash);}
    @Test void persistedMailRelistAndFavoritesSurviveRealStoreReload()throws Exception{var e=fresh();e.favorite("a",W,true);var store=new MarketStore(dir.resolve("market.json"));store.save(e.state);var r=commit(e,0,16,120,store::save);var loaded=new MarketEngine(e.config,new MarketStore(dir.resolve("market.json")).load());assertEquals(MarketStore.GSON.toJson(r.engine().state),MarketStore.GSON.toJson(loaded.state));assertTrue(loaded.account("a").favorites.contains(W));}
}
