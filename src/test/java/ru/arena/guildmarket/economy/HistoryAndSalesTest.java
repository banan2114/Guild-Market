package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HistoryAndSalesTest {
    private MarketEngine market(){var c=new MarketConfig();c.npcListings=false;c.volatility=0;return new MarketEngine(c,new MarketState());}
    @Test void onlyPlayerAuctionSalesEmitEventsAndDrainOnce(){var e=market();e.list("a","minecraft:wheat",64,100);e.advanceHour();var sales=e.drainSales();assertFalse(sales.isEmpty());assertEquals("a",sales.getFirst().owner());assertTrue(sales.getFirst().net()>0);assertTrue(e.drainSales().isEmpty());}
    @Test void npcOnlyMarketDoesNotNotifyAnyPlayer(){var e=new MarketEngine(new MarketConfig(),new MarketState());for(int i=0;i<10;i++)e.advanceHour();assertTrue(e.drainSales().isEmpty());}
    @Test void summariesGroupSameOwnerAndDoNotMixAccounts(){var sales=List.of(new SaleNotifications.Sale("a","w","Пшеница",2,190),new SaleNotifications.Sale("a","w","Пшеница",3,285),new SaleNotifications.Sale("b","c","Уголь",1,300));var s=SaleNotifications.summarize(sales);assertEquals(2,s.size());assertEquals(5,s.getFirst().count());assertEquals(475,s.getFirst().net());assertTrue(s.getFirst().chat().contains("Пшеница × 5"));assertFalse(s.getFirst().chat().contains("Уголь"));}
    @Test void manyItemsProduceOneShortNotification(){var sales=new ArrayList<SaleNotifications.Sale>();for(int i=0;i<40;i++)sales.add(new SaleNotifications.Sale("a","item"+i,"Товар "+i,1,100));var s=SaleNotifications.summarize(sales);assertEquals(1,s.size());assertEquals(4000,s.getFirst().net());assertTrue(s.getFirst().chat().contains("ещё 38 видов"));assertTrue(s.getFirst().chat().length()<300);}
    @Test void saleEventsAreNotReplayedOnReloadButHistorySurvives()throws Exception{var e=market();e.list("a","minecraft:wheat",64,100);e.advanceHour();assertFalse(e.account("a").journal.stream().filter(s->s.contains("NPC купил")).toList().isEmpty());var r=new MarketEngine(e.config,StateJson.decode(MarketStore.GSON.toJson(e.state)));assertTrue(r.drainSales().isEmpty());assertEquals(e.account("a").journal,r.account("a").journal);}
    @Test void persistentHistoryKeepsNewestTwoHundredEntries()throws Exception{var e=market();var a=e.account("a");for(int i=0;i<240;i++)e.log(a,"Запись "+i);assertEquals(200,a.journal.size());assertTrue(a.journal.getFirst().endsWith("239"));assertTrue(a.journal.getLast().endsWith("40"));var state=StateJson.decode(MarketStore.GSON.toJson(e.state));assertEquals(a.journal,state.accounts.get("a").journal);}
    @Test void oldConfigEnablesNotificationsByDefault(){var c=MarketStore.GSON.fromJson("{\"schema\":1,\"npcBuyers\":true}",MarketConfig.class);assertTrue(c.saleNotifications);c.validate();}
    @Test void historyLargerThanLimitIsRejected()throws Exception{var e=market();var a=e.account("a");for(int i=0;i<201;i++)a.journal.add("operation");assertThrows(java.io.IOException.class,()->StateJson.decode(MarketStore.GSON.toJson(e.state)));}
    @Test void historyFiltersAreIndependentOfUiTabs(){var entries=List.of("Ч1 · NPC купил 2 Пшеница: +1.90 кр.","Ч2 · Куплено 1 Алмаз за 160 кр.","Ч3 · Гильдия: −1 Уголь, +2 кр.","Ч4 · Лот #2 снят.","Ч5 · Почта: получено 3 шт.");assertEquals(2,HistoryUi.filter(entries,"",HistoryUi.Kind.SALES).size());assertEquals(1,HistoryUi.filter(entries,"алм",HistoryUi.Kind.PURCHASES).size());assertEquals(1,HistoryUi.filter(entries,"",HistoryUi.Kind.MAIL).size());assertTrue(HistoryUi.filter(entries,"алм",HistoryUi.Kind.SALES).isEmpty());}
    @Test void displayedDurationUsesConfiguredClockNotWallClock(){assertEquals("5 мин игры",HistoryUi.duration(5,1200));assertEquals("1 ч 12 мин игры",HistoryUi.duration(72,1200));assertEquals("10 мин игры",HistoryUi.duration(5,2400));assertTrue(HistoryUi.display("Ч4 · Куплено 1 Уголь",1200).startsWith("4 мин игры ·"));}
}
