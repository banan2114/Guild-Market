package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Stage-4 release conditions: bounded price elasticity, conserved substitution inside groups,
 * one-way capped derived fuel demand, inert flag, determinism. */
class ElasticityTest {
    static final String WHEAT="minecraft:wheat", DIAMOND="minecraft:diamond", COAL="minecraft:coal",
            OAK="minecraft:oak_log", SPRUCE="minecraft:spruce_log", COBBLE="minecraft:cobblestone", STONE="minecraft:stone",
            IRON="minecraft:iron_ingot", GOLD="minecraft:gold_ingot", RAW="minecraft:raw_iron", COPPER="minecraft:copper_ingot";

    MarketEngine quiet(){var c=new MarketConfig();c.npcListings=false;c.volatility=0;c.longEventsEnabled=false;c.warehousesEnabled=false;return new MarketEngine(c,new MarketState());}
    MarketConfig.Good good(MarketEngine e,String id){return e.config.goods.stream().filter(g->g.id().equals(id)).findFirst().orElseThrow();}
    void setPrice(MarketEngine e,String id,long price){e.quote(id).price=price;}

    @Test void flagDisabledRestoresUnity(){
        var c=new MarketConfig();c.elasticityEnabled=false;var e=new MarketEngine(c,new MarketState());
        setPrice(e,DIAMOND,900_000);setPrice(e,OAK,44);setPrice(e,SPRUCE,920);
        for(var g:e.config.goods){assertEquals(1.0,e.elasticity().priceResponse(g.id()));assertEquals(1.0,e.elasticity().substitutionWeight(g.id()));assertEquals(1.0,e.elasticity().demandMultiplier(g.id()));assertEquals(1.0,e.elasticity().consumptionMultiplier(g.id()));}
        assertEquals(1.0,e.elasticity().fuelMultiplier());
    }
    @Test void luxuriesReactMoreStronglyThanNecessities(){
        var e=quiet();
        long wheatBase=good(e,WHEAT).basePrice(),diamondBase=good(e,DIAMOND).basePrice();
        setPrice(e,WHEAT,wheatBase*4);setPrice(e,DIAMOND,diamondBase*4);
        assertTrue(e.elasticity().priceResponse(DIAMOND)<e.elasticity().priceResponse(WHEAT));
        assertTrue(e.elasticity().priceResponse(WHEAT)<1.0);
        // Necessities keep most of their demand at 4x; the multiplier stays inside clamps.
        assertTrue(e.elasticity().priceResponse(WHEAT)>0.70);
        assertEquals(Elasticity.DEMAND_MIN,e.elasticity().priceResponse(DIAMOND),1e-9);
    }
    @Test void necessaryGoodsSustainDemandOptionalGoodsShedIt(){
        var e=quiet();
        assertEquals(1.0,e.elasticity().demandMultiplier(WHEAT));
        setPrice(e,WHEAT,good(e,WHEAT).basePrice()/2);
        assertTrue(e.elasticity().demandMultiplier(WHEAT)>1.0);
        setPrice(e,DIAMOND,good(e,DIAMOND).basePrice()/2);
        assertTrue(e.elasticity().demandMultiplier(DIAMOND)>e.elasticity().demandMultiplier(WHEAT));
    }
    @Test void substitutionShiftsDemandToCheaperMemberAndConservesGroupTotal(){
        var e=quiet();
        setPrice(e,SPRUCE,good(e,SPRUCE).basePrice()*4);
        double wOak=e.elasticity().substitutionWeight(OAK),wSpruce=e.elasticity().substitutionWeight(SPRUCE);
        assertTrue(wOak>1.0);assertTrue(wSpruce<1.0);
        double oakLiq=good(e,OAK).liquidity(),spruceLiq=good(e,SPRUCE).liquidity();
        assertEquals(oakLiq+spruceLiq,wOak*oakLiq+wSpruce*spruceLiq,1e-6);
        // Symmetric case: equal prices give unity weights.
        var e2=quiet();
        assertEquals(1.0,e2.elasticity().substitutionWeight(OAK),1e-9);
        // Cobblestone/stone group behaves the same way and is independent from the logs group.
        setPrice(e,STONE,good(e,STONE).basePrice()*4);
        assertTrue(e.elasticity().substitutionWeight(COBBLE)>1.0);
        assertTrue(e.elasticity().substitutionWeight(OAK)>1.0);
    }
    @Test void substitutionLeavesGroupOutsidersAlone(){
        var e=quiet();
        setPrice(e,OAK,good(e,OAK).basePrice()*4);setPrice(e,SPRUCE,good(e,SPRUCE).basePrice()/4);
        assertEquals(1.0,e.elasticity().substitutionWeight(WHEAT));
        assertEquals(1.0,e.elasticity().substitutionWeight(COAL));
    }
    @Test void demandMultiplierStaysWithinClampsAtExtremes(){
        var e=quiet();
        for(long mult : new long[]{1,4,16,64}){
            setPrice(e,DIAMOND,good(e,DIAMOND).basePrice()*mult);
            double m=e.elasticity().demandMultiplier(DIAMOND);
            assertTrue(m>=Elasticity.DEMAND_MIN&&m<=Elasticity.DEMAND_MAX,"out of clamps at "+mult+"x: "+m);
        }
        setPrice(e,OAK,good(e,OAK).basePrice()*64);
        setPrice(e,SPRUCE,good(e,SPRUCE).basePrice());
        double m=e.elasticity().demandMultiplier(SPRUCE);
        assertTrue(m<=Elasticity.DEMAND_MAX);
    }
    @Test void fuelDemandIsFlatAtBasePricesAndCappedWhenMetalsSoar(){
        var e=quiet();
        assertEquals(1.0,e.elasticity().fuelMultiplier(),1e-9);
        long iron=good(e,IRON).basePrice(),gold=good(e,GOLD).basePrice(),raw=good(e,RAW).basePrice(),copper=good(e,COPPER).basePrice();
        setPrice(e,IRON,iron*2);setPrice(e,GOLD,gold*2);setPrice(e,RAW,raw*2);setPrice(e,COPPER,copper*2);
        double f=e.elasticity().fuelMultiplier();
        assertEquals(1.0+Elasticity.FUEL_COUPLING,f,1e-9);
        setPrice(e,IRON,iron*100);setPrice(e,GOLD,gold*100);setPrice(e,RAW,raw*100);setPrice(e,COPPER,copper*100);
        assertEquals(Elasticity.FUEL_MAX,e.elasticity().fuelMultiplier(),1e-9);
        // Only fuels are affected.
        assertEquals(Elasticity.FUEL_MAX,e.elasticity().consumptionMultiplier(COAL),1e-9);
        assertEquals(1.0,e.elasticity().consumptionMultiplier(WHEAT),1e-9);
    }
    @Test void derivedFuelBurnDrainsCoalStockFasterWhenMetalsScarce(){
        var base=quiet();base.config.warehousesEnabled=true;
        var scarce=quiet();scarce.config.warehousesEnabled=true;
        for(var id : List.of(IRON,GOLD,RAW,COPPER)) setPrice(scarce,id,good(scarce,id).basePrice()*4);
        new Warehouses(base).advance();new Warehouses(scarce).advance();
        double b=base.warehouses().stock(COAL),s=scarce.warehouses().stock(COAL);
        assertTrue(s<b,"expected faster coal drain under metal scarcity: base="+b+" scarce="+s);
        // Unrelated goods are identical between the two worlds.
        assertEquals(base.warehouses().stock(WHEAT),scarce.warehouses().stock(WHEAT),1e-9);
    }
    @Test void priceResponseIsMonotoneInPrice(){
        var e=quiet();long b=good(e,DIAMOND).basePrice();
        double prev=Double.POSITIVE_INFINITY;
        for(long p : new long[]{b/4,b/2,b,b*2,b*4}){
            setPrice(e,DIAMOND,Math.max(1,p));
            double m=e.elasticity().priceResponse(DIAMOND);
            assertTrue(m<=prev+1e-9,"not monotone at price "+p);prev=m;
        }
    }
    @Test void determinismHoldsAcrossLoads(){
        var a=quiet();var b=quiet();
        for(int i=0;i<48;i++){a.advanceHour();b.advanceHour();}
        assertEquals(ru.arena.guildmarket.MarketStore.GSON.toJson(a.state),ru.arena.guildmarket.MarketStore.GSON.toJson(b.state));
        a.validateState();
    }
}
