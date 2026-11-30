package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReturnsAndDiagnosticsTest {
    static final String W="minecraft:wheat";
    MarketEngine fresh(){var c=new MarketConfig();c.npcListings=false;c.npcBuyers=false;c.orderLifetimeHours=1;return new MarketEngine(c,new MarketState());}
    @Test void expiryEmitsExactRemainingGoodsOnce(){var e=fresh();e.list("a",W,16,120);e.state.orders.getFirst().count=7;e.advanceHour();var events=e.drainReturns();assertEquals(1,events.size());assertEquals(7,events.getFirst().count());assertEquals(7,e.account("a").mailbox.get(W));assertTrue(e.drainReturns().isEmpty());e.advanceHour();assertTrue(e.drainReturns().isEmpty());}
    @Test void fullMailboxRetainsEscrowWithoutFalseNotificationThenRetries(){var e=fresh();e.list("a",W,16,120);e.account("a").mailbox.put(W,1000000);e.advanceHour();assertTrue(e.drainReturns().isEmpty());assertEquals(16,e.state.orders.getFirst().count);assertEquals("Ожидает возврата",OrderDiagnostics.inspect(e,e.state.orders.getFirst()).label());e.acknowledgeMail("a",W,16);e.advanceHour();assertEquals(16,e.drainReturns().getFirst().count());assertTrue(e.state.orders.isEmpty());assertEquals(1000000,e.account("a").mailbox.get(W));}
    @Test void cancelIsAlreadyReportedByReplyAndDoesNotProduceDuplicateExpiryAlert(){var e=fresh();var order=e.list("a",W,16,120);e.cancel("a",order.id);e.advanceHour();assertTrue(e.drainReturns().isEmpty());}
    @Test void returnEventsAreNotReplayedOnReload()throws Exception{var e=fresh();e.list("a",W,16,120);e.advanceHour();var loaded=new MarketEngine(e.config,StateJson.decode(MarketStore.GSON.toJson(e.state)));assertTrue(loaded.drainReturns().isEmpty());assertEquals(16,loaded.account("a").mailbox.get(W));}
    @Test void returnSummariesGroupByOwnerAndRemainShort(){var events=new ArrayList<ReturnNotifications.Return>();for(int i=0;i<40;i++)events.add(new ReturnNotifications.Return("a","i"+i,"Товар "+i,2));events.add(new ReturnNotifications.Return("b",W,"Пшеница",3));var result=ReturnNotifications.summarize(events);assertEquals(2,result.size());assertEquals(80,result.getFirst().count());assertTrue(result.getFirst().chat().contains("ещё 38 видов"));assertTrue(result.getFirst().chat().length()<400);}
    @Test void disabledBuyersAreExplained(){var e=fresh();var o=e.list("a",W,1,100);assertEquals("Покупатели выключены",OrderDiagnostics.inspect(e,o).label());}
    @Test void priceAboveCurrentMaximumIsNotFalselyCalledSellable(){var e=fresh();e.config.npcBuyers=true;var o=e.list("a",W,1,200);assertEquals("Цена выше спроса",OrderDiagnostics.inspect(e,o).label());assertTrue(OrderDiagnostics.inspect(e,o).details().contains("не прогноз"));}
    @Test void budgetAndCompetitorsAreCurrentObservations(){var e=fresh();e.config.npcBuyers=true;var first=e.list("a",W,1,90);var second=e.list("a",W,1,100);assertEquals("Ожидает спроса",OrderDiagnostics.inspect(e,first).label());assertEquals("Есть конкуренция",OrderDiagnostics.inspect(e,second).label());e.state.buyerFunds=0;assertEquals("Не хватает бюджета",OrderDiagnostics.inspect(e,second).label());}
    @Test void expiredNpcOffersAreNotCalledCompetition(){var e=new MarketEngine(new MarketConfig(),new MarketState());var o=e.list("a",W,1,100);for(var offer:e.state.offers){offer.expires=e.state.hour;offer.unitPrice=1;}assertEquals("Ожидает спроса",OrderDiagnostics.inspect(e,o).label());}
    @Test void diagnosticsDoNotAdvanceRandomGeneratorOrModifyState(){var e=fresh();e.config.npcBuyers=true;var order=e.list("a",W,1,120);String before=MarketStore.GSON.toJson(e.state);for(int i=0;i<100;i++)OrderDiagnostics.inspect(e,order);assertEquals(before,MarketStore.GSON.toJson(e.state));}
    @Test void missingNewNotificationFieldDefaultsToEnabled(){var c=MarketStore.GSON.fromJson("{\"schema\":1}",MarketConfig.class);assertTrue(c.returnNotifications);}
}
