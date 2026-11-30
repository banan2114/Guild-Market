package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static ru.arena.guildmarket.economy.InventoryOpsTest.OPS;
import ru.arena.guildmarket.economy.InventoryOpsTest.Stack;

class MailboxTransfersTest {
    static final String W="minecraft:wheat",C="minecraft:coal";
    MarketEngine fresh(){var e=new MarketEngine(new MarketConfig(),new MarketState());e.account("a").mailbox.put(W,100);e.account("a").mailbox.put(C,10);return e;}
    Stack template(String id){return new Stack(id,"default",1,64);}
    Stack empty(){return new Stack("empty","default",0,64);}
    ArrayList<Stack> copy(List<Stack> inv){return new ArrayList<>(inv.stream().map(s->s.copy(s.count)).toList());}
    @Test void itemSpecificCollectionDoesNotTouchOtherMail(){var e=fresh();var inv=new ArrayList<>(List.of(empty()));var r=MailboxTransfers.claim(e,"a",inv,W,16,this::template,OPS);assertEquals(16,r.delivered());assertEquals(84,e.account("a").mailbox.get(W));assertEquals(10,e.account("a").mailbox.get(C));assertEquals(W,inv.getFirst().item);assertEquals(16,inv.getFirst().count);}
    @Test void fullInventoryAcknowledgesNothingAndDoesNotAddFalseHistory(){var e=fresh();int history=e.account("a").journal.size();var inv=new ArrayList<>(List.of(new Stack(C,"default",64,64)));var r=MailboxTransfers.claim(e,"a",inv,W,64,this::template,OPS);assertEquals(0,r.delivered());assertEquals(110,r.remaining());assertEquals(history,e.account("a").journal.size());}
    @Test void partialDeliveryLeavesExactRemainder(){var e=fresh();var inv=new ArrayList<>(List.of(new Stack(W,"default",62,64)));var r=MailboxTransfers.claim(e,"a",inv,W,64,this::template,OPS);assertEquals(2,r.delivered());assertEquals(98,e.account("a").mailbox.get(W));assertEquals(64,inv.getFirst().count);}
    @Test void bulkClaimsAllTypesWithoutDroppingRemainder(){var e=fresh();var inv=new ArrayList<>(List.of(empty(),empty(),empty()));var r=MailboxTransfers.claim(e,"a",inv,null,Integer.MAX_VALUE,this::template,OPS);assertEquals(110,r.delivered());assertEquals(0,r.remaining());assertTrue(e.account("a").mailbox.isEmpty());assertEquals(2,r.items().size());assertTrue(e.account("a").journal.getFirst().contains("Почта: получено 110"));}
    @Test void boundedSingleClaimAndMissingItemAreSafe(){var e=fresh();var inv=new ArrayList<>(List.of(empty()));for(int n:new int[]{0,-1,65})assertThrows(IllegalArgumentException.class,()->MailboxTransfers.claim(e,"a",inv,W,n,this::template,OPS));assertThrows(IllegalArgumentException.class,()->MailboxTransfers.claim(e,"a",inv,"minecraft:bedrock",1,this::template,OPS));assertEquals(0,MailboxTransfers.claim(e,"a",inv,"minecraft:diamond",1,this::template,OPS).delivered());assertEquals(100,e.account("a").mailbox.get(W));}
    @Test void repeatedCollectionCannotDuplicateExhaustedItem(){var e=fresh();e.account("a").mailbox.put(W,4);var inv=new ArrayList<>(List.of(empty()));assertEquals(4,MailboxTransfers.claim(e,"a",inv,W,64,this::template,OPS).delivered());assertEquals(0,MailboxTransfers.claim(e,"a",inv,W,64,this::template,OPS).delivered());assertEquals(4,inv.getFirst().count);}
    @Test void failureToSaveSingleItemClaimRollsBackMailAndInventory(){var e=fresh();var live=new ArrayList<>(List.of(empty()));assertThrows(IOException.class,()->MarketTransactions.execute(e,0,()->copy(live),this::copy,(s,inv)->MailboxTransfers.claim(s,"a",inv,W,64,this::template,OPS),inv->{live.clear();live.addAll(copy(inv));},state->{throw new IOException("disk full");}));assertEquals(100,e.account("a").mailbox.get(W));assertEquals(0,live.getFirst().count);}
}
