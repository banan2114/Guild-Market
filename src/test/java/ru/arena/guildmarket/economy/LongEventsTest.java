package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Stage-3 release conditions: events shift real flows (not price multipliers), phases derive
 * from hours so reloads never skip deadlines, residuals apply exactly once and stay bounded,
 * additive migration, strict JSON, disabled-flag parity and a bounded long run. */
class LongEventsTest {
    static final String IRON="minecraft:iron_ingot", W="minecraft:wheat", COBBLE="minecraft:cobblestone",
        DIRT="minecraft:dirt", STRING="minecraft:string", NETHERRACK="minecraft:netherrack";
    MarketEngine fresh(){return new MarketEngine(new MarketConfig(),new MarketState());}
    MarketEngine off(){var c=new MarketConfig();c.longEventsEnabled=false;return new MarketEngine(c,new MarketState());}
    double stock(MarketEngine e,String id){return e.warehouses().stock(id);}
    double ratio(MarketEngine e,String id){return e.warehouses().ratio(id);}
    MarketState.LongEvent ev(String type,long start){var v=new MarketState.LongEvent();v.type=type;v.sector=LongEvents.sectorOf(type);v.start=start;return v;}
    /** Age an injected event hour by hour, advancing only warehouse flows (no spawn/completion). */
    void age(MarketEngine e,MarketState.LongEvent v,int from,int to){for(int h=from;h<to;h++){e.state.hour=v.start+h;e.warehouses().advance();}}

    @Test void disabledFlagIsInertAndPreGraceParityHolds(){
        var a=off();long rng=a.state.randomState;
        for(int h=0;h<500;h++)a.advanceHour();
        assertTrue(a.state.longEvents.isEmpty());assertEquals(1.0,a.state.foodResidual);assertEquals(1.0,a.state.routeResidual);
        assertEquals("",a.longEvents().news());
        for(var g:a.config.goods){assertEquals(1.0,a.longEvents().supplyFactor(g.id()));assertEquals(1.0,a.longEvents().consumptionFactor(g.id()));}
        // Before the grace period an enabled world is byte-identical to a disabled one (same seed).
        var b=off();var c=fresh();
        for(int h=0;h<71;h++){b.advanceHour();c.advanceHour();}
        assertEquals(MarketStore.GSON.toJson(b.state),MarketStore.GSON.toJson(c.state));
    }
    @Test void eventsSpawnOnlyAfterGraceOnDailyBoundaries(){
        var e=fresh();
        for(int h=0;h<71;h++)e.advanceHour();
        assertTrue(e.state.longEvents.isEmpty());
        for(int h=0;h<1000;h++){
            e.advanceHour();
            for(var v:e.state.longEvents){assertTrue(v.start>=LongEvents.GRACE_HOURS);assertEquals(0,v.start%24);}
        }
    }
    @Test void atMostTwoConcurrentOnePerSectorNoDuplicateType(){
        var e=fresh();
        for(int h=0;h<3000;h++){
            e.advanceHour();
            assertTrue(e.state.longEvents.size()<=LongEvents.MAX_ACTIVE);
            Set<String> sectors=new HashSet<>(),types=new HashSet<>();
            for(var v:e.state.longEvents){assertTrue(sectors.add(v.sector));assertTrue(types.add(v.type));}
        }
    }
    @Test void mineCollapseDrainsMineStockIntoDeficitGradually(){
        var e=fresh();var v=ev(LongEvents.MINE_COLLAPSE,0);e.state.longEvents.add(v);
        double t=e.warehouses().target(IRON);
        age(e,v,0,12);double s12=stock(e,IRON);
        age(e,v,12,24);double s24=stock(e,IRON);
        age(e,v,24,48);double s48=stock(e,IRON);
        assertTrue(s12<t&&s24<s12&&s48<s24);
        assertTrue(ratio(e,IRON)<Warehouses.DEFICIT_BELOW);assertTrue(stock(e,IRON)>=0);
        assertEquals("Дефицит",e.warehouses().status(IRON).label());
        assertEquals(1.0,ratio(e,W),1e-9); // a farm good is untouched by a mine collapse
    }
    @Test void mineRecoveryRefillsGraduallyNotInstantly(){
        var e=fresh();var v=ev(LongEvents.MINE_COLLAPSE,1);e.state.longEvents.add(v);
        age(e,v,0,48);double low=stock(e,IRON);
        age(e,v,48,96);double atCompletion=stock(e,IRON);
        assertTrue(atCompletion>low);assertTrue(atCompletion<e.warehouses().target(IRON)*.9);
        e.state.hour=97;e.longEvents().advance();assertTrue(e.state.longEvents.isEmpty());
        for(int h=0;h<300;h++){e.state.hour=97+h;e.warehouses().advance();}
        assertEquals(e.warehouses().target(IRON),stock(e,IRON),1.0);
    }
    @Test void settlementDrainsMaterialsAndBiasesContractBoard(){
        var e=fresh();var v=ev(LongEvents.SETTLEMENT,0);e.state.longEvents.add(v);
        age(e,v,0,72);
        assertTrue(ratio(e,COBBLE)<Warehouses.DEFICIT_BELOW);
        assertEquals(1.0,ratio(e,DIRT),1e-9); // a non-material build good is untouched
        assertTrue(ratio(e,W)<1.0); // food consumption rises mildly
        // The build contract board now covers the settlement's material needs.
        e.state.hour=96;e.state.contractDay=-1;e.contracts().advance();
        var build=e.state.contracts.stream().filter(c->c.sector.equals("build")).findFirst().orElseThrow();
        assertTrue(LongEvents.BUILD_MATERIALS.contains(build.item));
    }
    @Test void settlementCompletionLeavesPersistedFoodResidualExactlyOnce()throws Exception{
        var e=fresh();var v=ev(LongEvents.SETTLEMENT,1);e.state.longEvents.add(v);
        e.state.hour=LongEvents.totalHours(LongEvents.SETTLEMENT)+1;e.longEvents().advance();
        assertTrue(e.state.longEvents.isEmpty());assertEquals(1.15,e.state.foodResidual,1e-9);
        assertEquals(1.15,e.longEvents().consumptionFactor(W),1e-9);assertEquals(1.0,e.longEvents().consumptionFactor(COBBLE),1e-9);
        var loaded=new MarketEngine(e.config,StateJson.decode(MarketStore.GSON.toJson(e.state)));
        assertEquals(1.15,loaded.state.foodResidual,1e-9);assertTrue(loaded.state.longEvents.isEmpty());
        loaded.longEvents().advance();assertEquals(1.15,loaded.state.foodResidual,1e-9);
    }
    @Test void tradeRouteFloodsRouteGoodsAndLeavesBoundedResidual()throws Exception{
        var e=fresh();var v=ev(LongEvents.TRADE_ROUTE,1);e.state.longEvents.add(v);
        age(e,v,0,96);
        assertTrue(ratio(e,STRING)>Warehouses.SURPLUS_ABOVE);
        assertEquals(1.0,ratio(e,NETHERRACK),1e-9); // a non-route wild good is untouched
        e.state.hour=LongEvents.totalHours(LongEvents.TRADE_ROUTE)+1;e.longEvents().advance();
        assertTrue(e.state.longEvents.isEmpty());assertEquals(1.15,e.state.routeResidual,1e-9);
        assertEquals(1.15,e.longEvents().supplyFactor(STRING),1e-9);
        var loaded=new MarketEngine(e.config,StateJson.decode(MarketStore.GSON.toJson(e.state)));
        assertEquals(1.15,loaded.state.routeResidual,1e-9);
    }
    @Test void residualsStayBoundedAcrossManyCompletedEvents(){
        var e=fresh();e.state.hour=1;
        for(int i=0;i<6;i++){var v=ev(LongEvents.SETTLEMENT,e.state.hour);e.state.longEvents.add(v);e.state.hour+=LongEvents.totalHours(LongEvents.SETTLEMENT);e.longEvents().advance();}
        assertEquals(LongEvents.FOOD_RESIDUAL_MAX,e.state.foodResidual,1e-9);
        for(int i=0;i<5;i++){var v=ev(LongEvents.TRADE_ROUTE,e.state.hour);e.state.longEvents.add(v);e.state.hour+=LongEvents.totalHours(LongEvents.TRADE_ROUTE);e.longEvents().advance();}
        assertEquals(LongEvents.ROUTE_RESIDUAL_MAX,e.state.routeResidual,1e-9);
        e.validateState();
    }
    @Test void reloadMidEventPreservesPhaseAndNeverRestoresDemand()throws Exception{
        var e=fresh();e.state.longEvents.add(ev(LongEvents.MINE_COLLAPSE,0));
        for(int h=0;h<40;h++)e.advanceHour(); // development phase, stock still draining, no spawns yet
        String json=MarketStore.GSON.toJson(e.state);
        var loaded=new MarketEngine(e.config,StateJson.decode(json));
        assertEquals(json,MarketStore.GSON.toJson(loaded.state));
        assertTrue(loaded.state.longEvents.stream().anyMatch(v->v.type.equals(LongEvents.MINE_COLLAPSE)&&v.start==0));
        assertEquals(40,loaded.state.hour);assertFalse(loaded.longEvents().news().isEmpty());
        double before=stock(loaded,IRON);loaded.advanceHour();
        assertEquals(41,loaded.state.hour);assertTrue(stock(loaded,IRON)<before); // demand keeps draining, not restored
    }
    @Test void migrationThreeToFourIsAdditive()throws Exception{
        var e=fresh();var c=e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();e.contracts().accept("a",c.id);
        var a=e.account("a");a.cash=999;a.mailbox.put(W,5);a.favorites.add(W);
        e.state.warehouseStock.put(IRON,123.0);
        var json=MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();json.addProperty("schema",3);
        for(String key:List.of("longEvents","foodResidual","routeResidual","loans","guildStats"))json.remove(key);json.getAsJsonObject("accounts").entrySet().forEach(en->{var ao=en.getValue().getAsJsonObject();ao.remove("reputation");ao.remove("stats");ao.remove("deedsMask");});if(json.has("contracts"))json.getAsJsonArray("contracts").forEach(ct->ct.getAsJsonObject().remove("bulk"));
        var loaded=new MarketEngine(e.config,StateJson.decode(json.toString()));
        assertEquals(8,loaded.state.schema);assertTrue(loaded.state.longEvents.isEmpty());
        assertEquals(1.0,loaded.state.foodResidual);assertEquals(1.0,loaded.state.routeResidual);
        assertEquals(MarketStore.GSON.toJson(a),MarketStore.GSON.toJson(loaded.account("a")));
        assertEquals(123.0,stock(loaded,IRON));assertEquals(c.count,loaded.warehouses().reserved(c.item));
        loaded.validateState();
    }
    @Test void eventFieldsCannotBeSmuggledIntoOldSchemas()throws Exception{
        var json=MarketStore.GSON.toJsonTree(fresh().state).getAsJsonObject();
        json.addProperty("schema",3);assertThrows(IOException.class,()->StateJson.decode(json.toString()));
        json.addProperty("schema",2);assertThrows(IOException.class,()->StateJson.decode(json.toString()));
    }
    @Test void corruptEventsAndResidualsAreRejected()throws Exception{
        var e=fresh();var bad=ev(LongEvents.MINE_COLLAPSE,0);bad.type="volcano";e.state.longEvents.add(bad);
        assertThrows(IllegalArgumentException.class,()->new MarketEngine(e.config,e.state));
        var e2=fresh();e2.state.longEvents.add(ev(LongEvents.MINE_COLLAPSE,0));e2.state.longEvents.add(ev(LongEvents.MINE_COLLAPSE,0));
        assertThrows(IllegalArgumentException.class,()->new MarketEngine(e2.config,e2.state));
        var e3=fresh();e3.state.longEvents.add(ev(LongEvents.MINE_COLLAPSE,10));
        assertThrows(IllegalArgumentException.class,()->new MarketEngine(e3.config,e3.state)); // start > hour
        var e4=fresh();e4.state.foodResidual=2.0;assertThrows(IllegalArgumentException.class,()->new MarketEngine(e4.config,e4.state));
        var json=MarketStore.GSON.toJsonTree(fresh().state).getAsJsonObject();
        json.addProperty("foodResidual",Double.NaN);assertThrows(IOException.class,()->StateJson.decode(json.toString()));
        var json2=MarketStore.GSON.toJsonTree(fresh().state).getAsJsonObject();
        json2.addProperty("routeResidual",1.5);assertThrows(IOException.class,()->StateJson.decode(json2.toString()));
        var json3=MarketStore.GSON.toJsonTree(fresh().state).getAsJsonObject();
        var arr=json3.getAsJsonArray("longEvents");arr.add(com.google.gson.JsonParser.parseString("{\"type\":\"settlement\",\"sector\":\"build\",\"start\":0}"));
        arr.add(com.google.gson.JsonParser.parseString("{\"type\":\"settlement\",\"sector\":\"build\",\"start\":0}"));
        arr.add(com.google.gson.JsonParser.parseString("{\"type\":\"settlement\",\"sector\":\"build\",\"start\":0}"));
        assertThrows(IOException.class,()->StateJson.decode(json3.toString()));
    }
    @Test void longRunWithEventsAndPlayerActivityStaysBounded(){
        var e=fresh();var rng=new Random(7);
        for(int h=0;h<5000;h++){
            e.advanceHour();
            if(h%5==0){var g=e.config.goods.get(rng.nextInt(e.config.goods.size()));int cap=e.vendorCapacity(g.id());if(cap>0)e.sellVendor("a",g.id(),Math.min(64,cap));}
            if(h%7==0){var candidates=e.state.offers.stream().filter(o->!MarketEngine.isOptOffer(o)).toList();if(!candidates.isEmpty()){var o=candidates.get(rng.nextInt(candidates.size()));int n=TradeMath.purchaseMaximum(e.account("a").cash,o.unitPrice,o.count);if(n>0)e.buy("a",o.id,n);}}
            if(h%24==0)for(var c:List.copyOf(e.state.contracts)){
                if(c.owner.isEmpty()){try{e.contracts().accept("a",c.id);}catch(IllegalArgumentException ignored){}}
                else e.contracts().deliver("a",c.id,c.item,Math.min(64,c.count-c.delivered),c.unitPrice);
            }
            if(h%250==0)e.validateState();
            assertTrue(e.state.longEvents.size()<=LongEvents.MAX_ACTIVE);
            assertTrue(e.state.foodResidual>=1&&e.state.foodResidual<=LongEvents.FOOD_RESIDUAL_MAX+1e-9);
            assertTrue(e.state.routeResidual>=1&&e.state.routeResidual<=LongEvents.ROUTE_RESIDUAL_MAX+1e-9);
            assertTrue(e.account("a").cash>=0&&e.state.buyerFunds>=0);
            for(var g:e.config.goods){var q=e.quote(g.id());assertTrue(q.price>=g.basePrice()/4&&q.price<=g.basePrice()*4);}
        }
        e.validateState();
        for(var g:e.config.goods){assertTrue(stock(e,g.id())>=0);assertTrue(stock(e,g.id())+e.warehouses().reserved(g.id())<=e.warehouses().capacity(g.id())+1e-6);}
    }
    @Test void eventScheduleIsDeterministicForSameSeed(){
        var a=fresh();var b=fresh();
        for(int h=0;h<1500;h++){a.advanceHour();b.advanceHour();}
        assertEquals(MarketStore.GSON.toJson(a.state),MarketStore.GSON.toJson(b.state));
    }
    @Test void shortTermHeadlineNeverOverlapsAnAffectedSector(){
        var e=fresh();
        for(int h=0;h<2000;h++){
            e.advanceHour();
            if(!e.state.eventSector.isEmpty())assertFalse(e.longEvents().affectsSector(e.state.eventSector));
        }
        var c=fresh();c.state.longEvents.add(ev(LongEvents.MINE_COLLAPSE,0));
        assertTrue(c.longEvents().affectsSector("mine"));assertFalse(c.longEvents().affectsSector("farm"));
        var s=fresh();s.state.longEvents.add(ev(LongEvents.SETTLEMENT,0));
        assertTrue(s.longEvents().affectsSector("build"));assertTrue(s.longEvents().affectsSector("farm"));
    }
    @Test void newsExplainsCauseWithoutPromisingExactPrices(){
        for(String type:LongEvents.types()){
            for(int age:new int[]{1,40,100}){
                var e=fresh();var v=ev(type,0);e.state.longEvents.add(v);e.state.hour=Math.min(age,LongEvents.totalHours(type)-1);
                String news=e.longEvents().news();
                assertFalse(news.isEmpty());assertTrue(news.length()<=512);
                assertFalse(news.matches(".*[0-9].*")); // no numeric price/deadline promises
            }
        }
    }
}
