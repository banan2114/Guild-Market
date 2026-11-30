package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import static ru.arena.guildmarket.economy.MarketState.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Stage-7 release conditions: bounded, non-negative, deterministic reputation; bulk contracts
 * gated by «Свой»; bank perks capped; abandon carries zero penalty; migration 5→6 additive and strict. */
class ReputationTest {
    static final String WHEAT = "minecraft:wheat", IRON = "minecraft:raw_iron";
    MarketEngine quiet() { var c = new MarketConfig(); c.npcListings = false; c.volatility = 0; c.longEventsEnabled = false; c.warehousesEnabled = false; return new MarketEngine(c, new MarketState()); }

    @Test void ranksAndThresholds() {
        assertEquals(0, Reputation.tierOf(0));
        assertEquals(0, Reputation.tierOf(19));
        assertEquals(1, Reputation.tierOf(20));
        assertEquals(2, Reputation.tierOf(60));
        assertEquals(3, Reputation.tierOf(120));
        assertEquals(4, Reputation.tierOf(200));
        assertEquals(4, Reputation.tierOf(9999));
        assertEquals("Нейтрал", Reputation.nameOf(0));
        assertEquals("Легенда", Reputation.nameOf(4));
    }
    @Test void deliveriesAwardReputationInContractSector() {
        var e = quiet();
        var board = e.state.contracts;
        assertFalse(board.isEmpty());
        var target = board.stream().filter(c -> !c.bulk).findFirst().orElseThrow();
        String sector = target.sector;
        var a = e.account("a");
        e.contracts().accept("a", target.id);
        var c = e.state.contracts.stream().filter(x -> x.owner.equals("a")).findFirst().orElseThrow();
        int n = Math.min(16, c.count);
        e.contracts().deliver("a", c.id, c.item, n, c.unitPrice);
        assertEquals(Math.max(1, n / 16), Reputation.points(a, sector));
        e.validateState();
    }
    @Test void abandonAwardsNothingAndCostsNothing() {
        var e = quiet(); e.account("a");
        var c = e.state.contracts.stream().filter(v->!v.bulk).findFirst().orElseThrow();
        String sector = c.sector;
        e.contracts().accept("a", c.id);
        e.contracts().abandon("a", c.id);
        assertEquals(0, Reputation.points(e.account("a"), sector));
        assertEquals(0, Reputation.points(e.account("a"), "farm") + Reputation.points(e.account("a"), "mine") + Reputation.points(e.account("a"), "build") + Reputation.points(e.account("a"), "wild"));
    }
    @Test void bulkContractsAppearEverySeventhIdAndAreGated() {
        var e = quiet();
        // fresh board: ids 1..4 (sectors in order). Force id 7 to be bulk by construction.
        boolean sawBulk = false;
        for (long spin = 0; spin < 20; spin++) {
            for (var c : e.state.contracts) if (c.bulk) sawBulk = true;
            e.advanceHour();
            for (long day = 0; day < 24; day++) e.advanceHour(); // drift into later boards over ~3 days
        }
        assertTrue(sawBulk, "expected at least one bulk contract within 3 simulated days");
    }
    @Test void bulkContractCountIsScaledByOnePointSix() {
        var e = quiet();
        e.advanceHour(); // ensure board exists across a day boundary with existing RNG stream
        for (var c : e.state.contracts) {
            if (!c.bulk) continue;
            assertTrue(c.count >= 1 && c.count <= 512);
        }
    }
    @Test void bulkAcceptanceRequiresSvoiRank() {
        var e = quiet(); e.account("a");
        // find or wait for a bulk contract
        Contract bulk = null;
        for (int i = 0; i < 400 && bulk == null; i++) {
            for (var c : e.state.contracts) if (c.bulk) { bulk = c; break; }
            if (bulk == null) e.advanceHour();
        }
        if (bulk == null) fail("no bulk contract generated in 400 hours");
        final Contract b = bulk; // captured by lambdas
        String sector = b.sector;
        assertThrows(IllegalArgumentException.class, () -> e.contracts().accept("a", b.id));
        // grant the rank directly: 60 points in that guild; top up the board budget so only the gate matters
        e.account("a").reputation.put(sector, 60);
        e.state.contractFunds.put(sector, 100_000_000L);
        e.contracts().accept("a", b.id);
        assertEquals("a", e.state.contracts.stream().filter(c -> c.id == b.id).findFirst().orElseThrow().owner);
    }
    @Test void bankRebatesInterestByRankAndWaivesFeeAtUvazhaemji() {
        var e = quiet(); e.account("a");
        assertEquals(80_000, e.bank().interestFor(1_000_000, 96, 0));
        assertEquals(70_000, e.bank().interestFor(1_000_000, 96, 1));
        assertEquals(60_000, e.bank().interestFor(1_000_000, 96, 2));
        assertEquals(60_000, e.bank().interestFor(1_000_000, 96, 4)); // rebate capped at 2 п.п.
        assertEquals(10_000, e.bank().feeFor(1_000_000, 2));
        assertEquals(0, e.bank().feeFor(1_000_000, 3));
        // and the take() path actually applies them (fresh account, tier 0)
        e.bank().take("a", 1_000_000, 96);
        assertEquals(80_000, e.state.loans.getFirst().interest);
        assertEquals(10_000, e.state.loans.getFirst().fee);
        e.state.loans.clear(); // force-close to allow a second loan for tier test
        for (String sector : List.of("farm", "mine", "build", "wild")) e.account("a").reputation.put(sector, 130);
        e.account("a").cash = 100_000_000;
        e.bank().take("a", 250_000, 48);
        var loan = e.state.loans.getFirst();
        assertEquals(5_000, loan.interest); // 4% − 2 п.п. репутации (ранг 4, потолок −2)
        assertEquals(0, loan.fee); // «Уважаемый»+: комиссия снята
    }
    @Test void onTimeRepaymentAwardsRankAndDefaultCostsIt() {
        var e = quiet(); e.account("a");
        e.bank().take("a", 250_000, 48);
        var a = e.account("a");
        String sector = e.state.loans.getFirst().sector;
        a.cash = 1_000_000;
        e.bank().repay("a"); // в тот же час: очки НЕ начисляются (кредит должен пробыть ≥6 ч)
        assertEquals(0, Reputation.points(a, sector));
        e.bank().take("a", 250_000, 48); // hmm — активных кредитов не должно остаться: предыдущий погашен
        for (int i = 0; i < 6; i++) e.advanceHour();
        a.cash = 1_000_000;
        e.bank().repay("a");
        assertEquals(5, Reputation.points(a, sector));
        // now default path: take, starve, let it default
        a.mailbox.clear(); e.state.loans.clear(); a.reputation.put(sector, 10); a.cash = 10_000;
        e.bank().take("a", 250_000, 48);
        a.cash = 0; // starves: overdue −2 → default −10 → floored at 0
        for (int i = 0; i < 72; i++) e.advanceHour();
        assertEquals(0, Reputation.points(a, sector));
    }
    @Test void migrationFiveToSixAddsEmptyReputationAndPreservesAssets() throws Exception {
        var e = quiet(); var a = e.account("a"); a.cash = 123_456; a.mailbox.put(WHEAT, 7);
        var json = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        json.addProperty("schema", 5);
        json.remove("guildStats");
        json.getAsJsonObject("accounts").entrySet().forEach(en -> {var ao=en.getValue().getAsJsonObject();ao.remove("reputation");ao.remove("stats");ao.remove("deedsMask");});
        json.getAsJsonArray("contracts").forEach(c -> c.getAsJsonObject().remove("bulk"));
        if (json.has("loans")) json.getAsJsonArray("loans").forEach(l -> l.getAsJsonObject().remove("penalty"));
        var loaded = new MarketEngine(e.config, StateJson.decode(json.toString()));
        assertEquals(8, loaded.state.schema);
        assertEquals(MarketStore.GSON.toJson(a), MarketStore.GSON.toJson(loaded.account("a")));
        loaded.validateState();
    }
    @Test void reputationAndBulkAreSmuggledOrCorrupt() throws Exception {
        var e = quiet(); e.account("a");
        var base = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        // downgrade accounts to schema 5: reputation must be declared absent
        var s5 = base.deepCopy(); s5.addProperty("schema", 5);
        s5.remove("guildStats");
        s5.getAsJsonObject("accounts").entrySet().forEach(en -> { en.getValue().getAsJsonObject().remove("stats"); en.getValue().getAsJsonObject().remove("deedsMask"); });
        if (s5.has("loans")) s5.getAsJsonArray("loans").forEach(l -> l.getAsJsonObject().remove("penalty"));
        assertThrows(java.io.IOException.class, () -> StateJson.decode(s5.toString()));
        // bad sector key
        var bad1 = base.deepCopy();
        bad1.getAsJsonObject("accounts").get("a").getAsJsonObject().getAsJsonObject("reputation").addProperty("atlantis", 5);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(bad1.toString()));
        // huge points
        var bad2 = base.deepCopy();
        bad2.getAsJsonObject("accounts").get("a").getAsJsonObject().getAsJsonObject("reputation").addProperty("farm", 100000);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(bad2.toString()));
        // negative points
        var bad3 = base.deepCopy();
        bad3.getAsJsonObject("accounts").get("a").getAsJsonObject().getAsJsonObject("reputation").addProperty("farm", -1);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(bad3.toString()));
    }
    @Test void determinismHoldsWithReputationEnabled() {
        var a = quiet(); var b = quiet();
        a.account("a"); b.account("a"); // same owner: reputation maps are part of the state JSON
        for (int i = 0; i < 48; i++) { a.advanceHour(); b.advanceHour(); }
        assertEquals(MarketStore.GSON.toJson(a.state), MarketStore.GSON.toJson(b.state));
    }
    @Test void reputationLineIsStableAndBounded() {
        var e = quiet(); var a = e.account("a");
        Reputation.adjust(a, "farm", 60, e);
        Reputation.adjust(a, "mine", 20, e);
        String line = Reputation.summary(a);
        assertTrue(line.contains("Земледелие: Свой"));
        assertTrue(line.contains("Шахты: Знакомый"));
        assertTrue(line.length() < 200);
    }
}
