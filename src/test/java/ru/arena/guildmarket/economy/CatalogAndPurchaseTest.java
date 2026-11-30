package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CatalogAndPurchaseTest {
    @Test void oneHundredTwentyDistinctGoodsThirtyPerSector(){var c=new MarketConfig();c.validate();assertEquals(128,c.goods.size());assertEquals(31,c.goods.stream().filter(g->g.sector().equals("farm")).count());assertEquals(30,c.goods.stream().filter(g->g.sector().equals("mine")).count());assertEquals(35,c.goods.stream().filter(g->g.sector().equals("build")).count());assertEquals(32,c.goods.stream().filter(g->g.sector().equals("wild")).count());assertEquals(128,c.goods.stream().map(MarketConfig.Good::id).distinct().count());}
    @Test void oldDefaultIdsExpandedWithoutLosingOverrides(){var c=new MarketConfig();c.goods=new ArrayList<>(c.goods.subList(0,40));var g=c.goods.getFirst();c.goods.set(0,new MarketConfig.Good(g.id(),"Своя пшеница",g.sector(),999,5));c.npcListings=false;c.guildBudget=12345;var json=MarketStore.GSON.toJsonTree(c).getAsJsonObject();json.remove("catalogEdition");assertTrue(CatalogUpgrade.apply(c,json));assertEquals(128,c.goods.size());assertEquals(3,c.catalogEdition);assertEquals(999,c.goods.getFirst().basePrice());assertEquals("Своя пшеница",c.goods.getFirst().name());assertFalse(c.npcListings);assertEquals(12345,c.guildBudget);c.validate();}
    @Test void customOrExplicitEditionNeverExpanded(){var c=new MarketConfig();c.goods=new ArrayList<>(c.goods.subList(0,40));var json=MarketStore.GSON.toJsonTree(c).getAsJsonObject();json.addProperty("catalogEdition",1);assertFalse(CatalogUpgrade.apply(c,json));json.remove("catalogEdition");c.goods.removeLast();assertFalse(CatalogUpgrade.apply(c,json));assertEquals(39,c.goods.size());}
    @Test void editionTwoDefaultsUpgradeToThreeWithoutLosingOverrides(){var c=new MarketConfig();c.goods=new ArrayList<>(c.goods.subList(0,120));c.catalogEdition=2;var g=c.goods.get(1);c.goods.set(1,new MarketConfig.Good(g.id(),"Свой лес",g.sector(),777,5));var json=MarketStore.GSON.toJsonTree(c).getAsJsonObject();assertTrue(CatalogUpgrade.apply(c,json));assertEquals(128,c.goods.size());assertEquals(3,c.catalogEdition);assertEquals("Свой лес",c.goods.get(1).name());assertEquals(777,c.goods.get(1).basePrice());assertEquals("minecraft:paper",c.goods.get(120).id());c.validate();}
    @Test void editionTwoOverriddenRowsStillExpandAndKeepOverrides(){var c=new MarketConfig();c.goods=new ArrayList<>(c.goods.subList(0,120));c.catalogEdition=2;var g=c.goods.get(50);c.goods.set(50,new MarketConfig.Good(g.id(),g.name(),g.sector(),g.basePrice()+1,g.liquidity()));var json=MarketStore.GSON.toJsonTree(c).getAsJsonObject();assertTrue(CatalogUpgrade.apply(c,json));assertEquals(128,c.goods.size());assertEquals(g.basePrice()+1,c.goods.get(50).basePrice());}
    @Test void editionTwoForeignIdSetNeverExpanded(){var c=new MarketConfig();c.goods=new ArrayList<>(c.goods.subList(0,120));c.catalogEdition=2;var g=c.goods.get(50);c.goods.set(50,new MarketConfig.Good("minecraft:my_custom_ore",g.name(),g.sector(),g.basePrice(),g.liquidity()));var json=MarketStore.GSON.toJsonTree(c).getAsJsonObject();assertFalse(CatalogUpgrade.apply(c,json));assertEquals(120,c.goods.size());assertEquals(2,c.catalogEdition);}
    @Test void priceTrendHourlyDirectionAndRounding(){assertEquals("▲ +5,2%",PriceTrend.label(1052,List.of(800L,1000L,1052L)));assertEquals("▼ −3,1%".replace('−','-'),PriceTrend.label(969,List.of(1000L,969L)));assertEquals("— 0,0%",PriceTrend.label(100,List.of(100L,100L)));assertEquals("Нет данных",PriceTrend.label(100,List.of(100L)));assertEquals("Нет данных",PriceTrend.label(100,List.of()));assertEquals("▲ <0,1%",PriceTrend.label(10001,List.of(10000L,10001L)));assertEquals(-1,PriceTrend.direction(90,List.of(100L,90L)));assertTrue(PriceTrend.tooltip(1052,List.of(1000L,1052L)).contains("предыдущий игровой час"));}
    @Test void enchantingChainPricesRespectMaterialCosts(){
        var c=new MarketConfig();
        long price=0;
        java.util.function.Function<String,Long> p2=id->c.goods.stream().filter(g->g.id().equals(id)).findFirst().orElseThrow().basePrice();
        assertTrue(p2.apply("minecraft:paper")<=3*p2.apply("minecraft:sugar_cane"),"бумага дороже тростника ×3");
        assertTrue(p2.apply("minecraft:book")>=3*p2.apply("minecraft:paper")+p2.apply("minecraft:leather"),"книга дешевле ингредиентов");
        assertTrue(p2.apply("minecraft:bookshelf")>=2*p2.apply("minecraft:book"),"полка дешевле двух книг");
        assertTrue(p2.apply("minecraft:enchanting_table")>=2*p2.apply("minecraft:diamond")+4*p2.apply("minecraft:obsidian")+p2.apply("minecraft:book"),"стол зачарования дешевле ингредиентов");
        assertTrue(p2.apply("minecraft:anvil")>=3*p2.apply("minecraft:iron_block")+4*p2.apply("minecraft:iron_ingot"),"наковальня дешевле ингредиентов");
    }
    @Test void purchaseMaxUsesSpecificOfferCashAndSixtyFourLimit(){assertEquals(16,TradeMath.purchaseMaximum(100000,10,16));assertEquals(3,TradeMath.purchaseMaximum(35,10,64));assertEquals(64,TradeMath.purchaseMaximum(Long.MAX_VALUE,1,512));assertEquals(0,TradeMath.purchaseMaximum(9,10,64));assertEquals(0,TradeMath.purchaseMaximum(100,0,64));assertEquals(0,TradeMath.purchaseMaximum(-1,10,64));assertEquals(0,TradeMath.purchaseMaximum(100,1,0));}
}
