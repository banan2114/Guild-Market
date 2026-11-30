package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Stage-2 release conditions: unified stock accounting, contract capacity reservations,
 * additive migration without asset reset, no demand restore on reload, bounded long run. */
class WarehousesTest {
    static final String W="minecraft:wheat",D="minecraft:diamond";
    MarketEngine fresh(){return new MarketEngine(new MarketConfig(),new MarketState());}
    MarketEngine quiet(){var c=new MarketConfig();c.npcListings=false;c.volatility=0;c.longEventsEnabled=false;return new MarketEngine(c,new MarketState());}
    double stock(MarketEngine e,String id){return e.warehouses().stock(id);}

    @Test void freshWorldStartsNormalWithUnityFactorsAndLegacyBid(){
        var e=fresh();
        for(var g:e.config.goods){
            assertEquals(g.liquidity()*24.0,stock(e,g.id()));assertEquals(0,e.warehouses().reserved(g.id()));
            assertEquals(1.0,e.warehouses().utility(g.id()));assertEquals(1.0,e.warehouses().demandFactor(g.id()));assertEquals(1.0,e.warehouses().fundamentalFactor(g.id()));
            assertEquals("Нормальные запасы",e.warehouses().status(g.id()).label());
            assertEquals(Math.max(1L,Math.round(e.quote(g.id()).price*.70)),e.vendorPrice(g.id()));
        }
        e.validateState();
    }
    @Test void vendorSalesFillStockAndDepressBidThenConsumptionRestores(){
        var e=quiet();long base=e.vendorPrice(W);
        e.sellVendor("a",W,64);e.sellVendor("a",W,8);
        assertEquals(576.0+72,stock(e,W));assertTrue(e.vendorPrice(W)<base);
        assertTrue(e.warehouses().utility(W)<1.0);
        double filled=stock(e,W);e.advanceHour();
        assertTrue(stock(e,W)<filled&&stock(e,W)>576);
        for(int i=0;i<300;i++)e.advanceHour();
        assertTrue(Math.abs(stock(e,W)-576)<1.0);assertTrue(Math.abs(e.warehouses().utility(W)-1.0)<.01);
    }
    @Test void playerPurchasesDrainStockIntoDeficit(){
        var e=fresh();e.account("a").cash=10_000_000;
        for(int h=0;h<96;h++){
            for(var o:List.copyOf(e.state.offers))if(o.item.equals(W)&&o.expires>e.state.hour){int n=Math.min(o.count,64);if(n>0)e.buy("a",o.id,n);}
            e.advanceHour();
        }
        assertTrue(stock(e,W)<.6*e.warehouses().target(W));assertTrue(stock(e,W)>=0);
        assertEquals("Дефицит",e.warehouses().status(W).label());
        assertTrue(e.warehouses().fundamentalFactor(W)>1);assertTrue(e.warehouses().demandFactor(W)>1);assertTrue(e.warehouses().utility(W)>1);
    }
    @Test void eachRealChannelIsCountedExactlyOnce(){
        var e=quiet();
        double s0=stock(e,W);e.sellVendor("a",W,10);assertEquals(s0+10,stock(e,W));
        var order=e.list("a",W,64,100);double s1=stock(e,W);e.advanceHour();int sold=64-order.count;
        assertTrue(sold>0);assertEquals(s1+(e.warehouses().target(W)-s1)*Warehouses.SUPPLY_REVERSION+sold,stock(e,W),1e-9);
        var c=e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();e.contracts().accept("a",c.id);
        double s2=stock(e,c.item);int r2=e.warehouses().reserved(c.item);int k=Math.min(5,c.count);
        e.contracts().deliver("a",c.id,c.item,k,c.unitPrice);
        assertEquals(s2+k,stock(e,c.item));assertEquals(r2-k,e.warehouses().reserved(c.item));
        var b=fresh();b.account("a").cash=1_000_000;var offer=b.state.offers.getFirst();
        double s3=stock(b,offer.item);int n=offer.count;b.buy("a",offer.id,n);assertEquals(s3-n,stock(b,offer.item),1e-9);
    }
    @Test void npcBuyingNpcSupplyIsInternalChurnNotDoubleCounted(){
        // Elasticity off: its fuel-vs-metal consumption link is orthogonal to this assertion
        // and the metal price path depends on the RNG stream (any catalog grows it).
        var c=new MarketConfig();c.elasticityEnabled=false;var e=new MarketEngine(c,new MarketState());
        String before=MarketStore.GSON.toJson(e.state.warehouseStock);
        boolean offerConsumed=false;
        for(int h=0;h<6;h++){
            var counts=new HashMap<Long,Integer>();for(var o:e.state.offers)counts.put(o.id,o.count);
            e.advanceHour();
            for(var o:e.state.offers){Integer old=counts.get(o.id);if(old!=null&&o.count<old)offerConsumed=true;}
            assertEquals(before,MarketStore.GSON.toJson(e.state.warehouseStock));
        }
        assertTrue(offerConsumed);
    }
    @Test void reservationGuaranteesDeliveryEvenWhenWarehouseIsFull(){
        var e=quiet();var c=e.state.contracts.stream().filter(v->v.item.equals(W)).findFirst().orElse(null);
        if(c==null){c=e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();}
        String item=c.item;int cap=e.warehouses().capacity(item);
        e.state.warehouseStock.put(item,(double)(cap-c.count));
        e.contracts().accept("a",c.id);assertEquals(c.count,e.warehouses().reserved(item));
        assertEquals(cap-c.count,stock(e,item),1e-9);
        assertEquals(0,e.vendorCapacity(item));assertEquals(0,e.warehouses().freeSpace(item));
        int delivered=0;
        while(delivered<c.count){int n=Math.min(64,c.count-delivered);e.contracts().deliver("a",c.id,c.item,n,c.unitPrice);delivered+=n;
            assertTrue(stock(e,item)<=cap+1e-9);assertEquals(c.count-delivered,e.warehouses().reserved(item));}
        assertEquals(cap,stock(e,item),1e-9);assertEquals(0,e.warehouses().reserved(item));e.validateState();
    }
    @Test void acceptIsRejectedWhenNoCapacityAndAbandonExpiryReleaseReservation(){
        var e=quiet();var c=e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();int cap=e.warehouses().capacity(c.item);
        e.state.warehouseStock.put(c.item,(double)cap);
        assertThrows(IllegalArgumentException.class,()->e.contracts().accept("a",c.id));
        e.state.warehouseStock.put(c.item,(double)(cap-c.count));
        e.contracts().accept("a",c.id);assertEquals(c.count,e.warehouses().reserved(c.item));
        e.contracts().abandon("a",c.id);assertEquals(0,e.warehouses().reserved(c.item));
        var c2=e.state.contracts.stream().filter(v->v.owner.isEmpty()).findFirst().orElseThrow();
        e.state.warehouseStock.put(c2.item,(double)(e.warehouses().capacity(c2.item)-c2.count));
        e.contracts().accept("a",c2.id);e.state.hour=c2.expires;e.contracts().advance();
        assertEquals(0,e.warehouses().reserved(c2.item));e.validateState();
    }
    @Test void reloadPreservesStockAndNeverRestoresDemand()throws Exception{
        var e=quiet();e.sellVendor("a",W,64);e.sellVendor("a",W,8);
        double surplus=stock(e,W);assertTrue(e.warehouses().utility(W)<1);
        String json=MarketStore.GSON.toJson(e.state);
        var loaded=new MarketEngine(e.config,StateJson.decode(json));
        assertEquals(json,MarketStore.GSON.toJson(loaded.state));
        assertEquals(surplus,stock(loaded,W));assertTrue(loaded.warehouses().utility(W)<1);
        loaded.advanceHour();assertTrue(stock(loaded,W)<surplus&&stock(loaded,W)>576);
    }
    @Test void schemaTwoMigrationKeepsAssetsAndDerivesReservations()throws Exception{
        var e=fresh();var c=e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();e.contracts().accept("a",c.id);e.contracts().deliver("a",c.id,c.item,1,c.unitPrice);
        var a=e.account("a");a.cash=12345;a.mailbox.put(W,7);a.favorites.add(W);a.reputation.clear();a.stats=new MarketState.AccountStats(); // schema 2 has no reputation/stats: compare the shared subset
        var json=MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();json.addProperty("schema",2);json.remove("warehouseStock");json.remove("warehouseReserved");for(String key:List.of("longEvents","foodResidual","routeResidual","loans","guildStats"))json.remove(key);json.getAsJsonObject("accounts").entrySet().forEach(en->{var ao=en.getValue().getAsJsonObject();ao.remove("reputation");ao.remove("stats");ao.remove("deedsMask");});if(json.has("contracts"))json.getAsJsonArray("contracts").forEach(ct->ct.getAsJsonObject().remove("bulk"));
        var loaded=new MarketEngine(e.config,StateJson.decode(json.toString()));
        assertEquals(8,loaded.state.schema);assertEquals(MarketStore.GSON.toJson(a),MarketStore.GSON.toJson(loaded.account("a")));
        assertEquals(c.count-1,loaded.warehouses().reserved(c.item));
        assertTrue(stock(loaded,c.item)<=loaded.warehouses().capacity(c.item)-(c.count-1)+1e-9);
        assertEquals(loaded.warehouses().target(W),stock(loaded,W));loaded.validateState();
    }
    @Test void warehouseFieldsCannotBeSmuggledIntoOldSchemas()throws Exception{
        var e=fresh();var json=MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        json.addProperty("schema",2);assertThrows(IOException.class,()->StateJson.decode(json.toString()));
        json.addProperty("schema",1);for(String key:List.of("contracts","contractFunds","contractDay","contractRandomState"))json.remove(key);
        assertThrows(IOException.class,()->StateJson.decode(json.toString()));
    }
    @Test void corruptStockAndMismatchedReservationAreRejected()throws Exception{
        var e=quiet();
        e.state.warehouseStock.put(W,-1.0);assertThrows(IllegalArgumentException.class,()->new MarketEngine(e.config,e.state));
        e.state.warehouseStock.put(W,(double)e.warehouses().capacity(W)+1);assertThrows(IllegalArgumentException.class,()->new MarketEngine(e.config,e.state));
        e.state.warehouseStock.put(W,576.0);e.state.warehouseReserved.put(W,1);assertThrows(IllegalArgumentException.class,()->new MarketEngine(e.config,e.state));
        var json=MarketStore.GSON.toJsonTree(quiet().state).getAsJsonObject();json.getAsJsonObject("warehouseStock").addProperty(W,Double.NaN);
        assertThrows(IOException.class,()->StateJson.decode(json.toString()));
        json.getAsJsonObject("warehouseStock").addProperty(W,-5);assertThrows(IOException.class,()->StateJson.decode(json.toString()));
        json.getAsJsonObject("warehouseReserved").addProperty(W,1.5);assertThrows(IOException.class,()->StateJson.decode(json.toString()));
    }
    @Test void disabledFlagRestoresLegacyMarketButKeepsLedger(){
        var cfg=new MarketConfig();cfg.warehousesEnabled=false;cfg.npcListings=false;cfg.volatility=0;
        var e=new MarketEngine(cfg,new MarketState());
        e.state.warehouseStock.put(W,(double)e.warehouses().capacity(W));
        assertEquals(1.0,e.warehouses().utility(W));assertEquals(1.0,e.warehouses().demandFactor(W));assertEquals(1.0,e.warehouses().fundamentalFactor(W));
        assertEquals(Math.round(e.quote(W).price*.70),e.vendorPrice(W));
        assertEquals(Math.min(72,e.config.guildBudget/e.vendorPrice(W)),e.vendorCapacity(W));
        e.sellVendor("a",W,64);assertEquals(e.warehouses().capacity(W),stock(e,W),1e-9);
        assertTrue(e.warehouses().status(W).note().contains("отключён"));e.validateState();
    }
    @Test void buyDeliverCycleConservesGoodsAndPaysExactlyOnce(){
        var e=fresh();e.account("a").cash=1_000_000_000;
        var c=e.state.contracts.stream().filter(v->!v.bulk&&e.state.offers.stream().anyMatch(o->o.item.equals(v.item))).findFirst().orElseGet(()->e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow());String item=c.item;
        int bought=0;long spent=0;
        boolean shelfHadItem=e.state.offers.stream().anyMatch(o->o.item.equals(item));
        for(var o:List.copyOf(e.state.offers))if(o.item.equals(item)){int n=o.count;bought+=n;spent+=o.unitPrice*n;e.buy("a",o.id,n);}
        double afterBuy=stock(e,item);assertEquals(e.warehouses().target(item)-bought,afterBuy,1e-9);
        long cashBefore=e.account("a").cash;long fundsBefore=e.state.contractFunds.get(c.sector);
        e.contracts().accept("a",c.id);
        int delivered=0;while(delivered<c.count){int n=Math.min(64,c.count-delivered);e.contracts().deliver("a",c.id,item,n,c.unitPrice);delivered+=n;}
        assertEquals(e.warehouses().target(item)-bought+c.count,stock(e,item),1e-9);
        assertEquals(cashBefore+c.unitPrice*c.count,e.account("a").cash);
        assertEquals(fundsBefore-c.unitPrice*c.count,e.state.contractFunds.get(c.sector));
        assertEquals(0,e.warehouses().reserved(item));if(shelfHadItem)assertTrue(spent>0);e.validateState();
    }
    @Test void partialBatchesPayExactIntegerMoneyAndCountStockOnce(){
        var e=quiet();var c=e.state.contracts.stream().filter(v->v.count>64).findFirst().orElseThrow();
        e.contracts().accept("a",c.id);long cash=e.account("a").cash;double s0=stock(e,c.item);int total=0;
        while(total<c.count){int n=Math.min(64,c.count-total);double before=stock(e,c.item);
            assertEquals(c.unitPrice*n,e.contracts().deliver("a",c.id,c.item,n,c.unitPrice));
            assertEquals(before+n,stock(e,c.item),1e-9);assertEquals(c.count-total-n,e.warehouses().reserved(c.item));total+=n;}
        assertEquals(cash+c.unitPrice*c.count,e.account("a").cash);assertEquals(s0+c.count,stock(e,c.item),1e-9);
        assertFalse(e.state.contracts.contains(c));e.validateState();
    }
    @Test void warehousesConsumeNoRandomGenerator(){
        var e=fresh();long rng=e.state.randomState,crng=e.state.contractRandomState;
        e.sellVendor("a",W,16);e.warehouses().advance();e.warehouses().status(W);e.warehouses().intake(W,5);e.warehouses().outtake(W,3);
        var c=e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();e.contracts().accept("a",c.id);e.contracts().deliver("a",c.id,c.item,1,c.unitPrice);
        assertEquals(rng,e.state.randomState);assertEquals(crng,e.state.contractRandomState);
    }
    @Test void statusBandsAndReservationNote(){
        var e=quiet();var w=e.warehouses();int t=w.target(W);
        e.state.warehouseStock.put(W,t*.5);assertEquals("Дефицит",w.status(W).label());
        e.state.warehouseStock.put(W,(double)t);assertEquals("Нормальные запасы",w.status(W).label());
        e.state.warehouseStock.put(W,t*2.0);assertEquals("Избыток",w.status(W).label());
        e.state.warehouseReserved.put(W,16);assertTrue(w.status(W).note().contains("зарезервировано 16"));
        e.state.warehouseReserved.put(W,0);
    }
    @Test void longRunWithPlayerActivityStaysBoundedAndConsistent(){
        var e=fresh();var rng=new Random(42);
        for(int h=0;h<5000;h++){
            e.advanceHour();
            if(h%5==0){var g=e.config.goods.get(rng.nextInt(e.config.goods.size()));int cap=e.vendorCapacity(g.id());if(cap>0)e.sellVendor("a",g.id(),Math.min(64,cap));}
            if(h%7==0){var candidates=e.state.offers.stream().filter(o->!MarketEngine.isOptOffer(o)).toList();if(!candidates.isEmpty()){var o=candidates.get(rng.nextInt(candidates.size()));int n=TradeMath.purchaseMaximum(e.account("a").cash,o.unitPrice,o.count);if(n>0)e.buy("a",o.id,n);}}
            if(h%24==0)for(var c:List.copyOf(e.state.contracts)){
                if(c.owner.isEmpty()){try{e.contracts().accept("a",c.id);}catch(IllegalArgumentException ignored){}}
                else e.contracts().deliver("a",c.id,c.item,Math.min(64,c.count-c.delivered),c.unitPrice);
            }
            if(h%250==0)e.warehouses().validate();
            assertTrue(e.state.buyerFunds>=0);assertTrue(e.account("a").cash>=0);
            for(var g:e.config.goods){var q=e.quote(g.id());assertTrue(q.price>=g.basePrice()/4&&q.price<=g.basePrice()*4);assertTrue(Double.isFinite(q.momentum));}
        }
        e.warehouses().validate();
        for(var g:e.config.goods){assertTrue(stock(e,g.id())>=0);assertTrue(stock(e,g.id())+e.warehouses().reserved(g.id())<=e.warehouses().capacity(g.id())+1e-6);}
    }
}
