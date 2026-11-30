package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Stage-6 release conditions: loans move guild money (never create it), interest is flat and
 * known in advance, one active loan per account, automatic collection, bounded default handling,
 * additive migration 4→5 and strict JSON. */
class BankTest {
    static final String WHEAT = "minecraft:wheat", IRON = "minecraft:raw_iron";
    MarketEngine quiet() { var c = new MarketConfig(); c.npcListings = false; c.volatility = 0; c.longEventsEnabled = false; c.warehousesEnabled = false; return new MarketEngine(c, new MarketState()); }
    long startFunds(MarketEngine e) { return e.state.guildFunds.values().stream().mapToLong(Long::longValue).sum(); }

    @Test void takeMovesMoneyNeverCreatesItAndLogs() {
        var e = quiet(); e.account("a");
        long fundsBefore = startFunds(e), cashBefore = e.account("a").cash;
        long id = e.bank().take("a", 1_000_000, 96);
        var a = e.account("a");
        long fee = TradeMath.roundedCharge(1_000_000, .01);
        assertEquals(cashBefore - fee + 1_000_000, a.cash);
        assertEquals(fundsBefore - 1_000_000 + fee, startFunds(e));
        var loan = e.state.loans.stream().filter(l -> l.id == id).findFirst().orElseThrow();
        assertEquals("open", loan.status); assertEquals("farm", loan.sector); // all sectors equal on day one; farm wins by order
        assertEquals(e.state.hour + 96, loan.due); assertEquals(TradeMath.roundedCharge(1_000_000, .08), loan.interest);
        assertTrue(a.journal.getFirst().contains("Кредит #" + id));
    }
    @Test void interestIsFlatPerTermAndTermIsFixed() {
        var e = quiet();
        assertEquals(20_000, e.bank().interestFor(1_000_000, 24));
        assertEquals(40_000, e.bank().interestFor(1_000_000, 48));
        assertEquals(80_000, e.bank().interestFor(1_000_000, 96));
        assertEquals(140_000, e.bank().interestFor(1_000_000, 168));
        assertEquals(280_000, e.bank().interestFor(1_000_000, 336));
        for (long bad : new long[]{12, 0, 49, 337, 48 + 24 + 1, -24})
            assertThrows(IllegalArgumentException.class, () -> e.bank().interestFor(1_000_000, bad));
    }
    @Test void freeChoiceTermIsHonouredAtIssuance() {
        var e = quiet(); var a = e.account("a");
        long id = e.bank().take("a", 250_000, 336);
        var loan = e.state.loans.getFirst();
        assertEquals(e.state.hour + 336, loan.due);
        assertEquals(TradeMath.roundedCharge(250_000, .28), loan.interest);
        var e2 = quiet(); e2.account("b");
        assertThrows(IllegalArgumentException.class, () -> e2.bank().take("b", 250_000, 350));
        assertTrue(e2.state.loans.isEmpty()); // недопустимый срок отклонён до движения денег
    }
    @Test void oneActiveLoanPerAccount() {
        var e = quiet(); e.account("a");
        e.bank().take("a", 250_000, 48);
        assertThrows(IllegalArgumentException.class, () -> e.bank().take("a", 250_000, 168));
    }
    @Test void disabledBankIssuesNothing() {
        var c = new MarketConfig(); c.bankEnabled = false; var e = new MarketEngine(c, new MarketState()); e.account("a");
        assertThrows(IllegalArgumentException.class, () -> e.bank().take("a", 250_000, 48));
    }
    @Test void boundsAndFeeAreEnforced() {
        var e = quiet(); e.account("a");
        assertThrows(IllegalArgumentException.class, () -> e.bank().take("a", 100_000, 48)); // below min
        assertThrows(IllegalArgumentException.class, () -> e.bank().take("a", 1_500_000, 48)); // above max
        var broke = quiet(); broke.account("b").cash = 100; // cannot cover the 1% fee
        assertThrows(IllegalArgumentException.class, () -> broke.bank().take("b", 250_000, 48));
    }
    @Test void guildFundsCapBorrowing() {
        var e = quiet(); e.account("a");
        for (String s : List.of("farm", "mine", "build", "wild")) e.state.guildFunds.put(s, 10_000L);
        assertThrows(IllegalArgumentException.class, () -> e.bank().take("a", 250_000, 48));
        assertTrue(e.state.loans.isEmpty());
    }
    @Test void repayEarlyPaysBackPrincipalInterestAndFeeFlow() {
        var e = quiet(); e.account("a");
        e.bank().take("a", 1_000_000, 96);
        long fundsAfterTake = startFunds(e);
        e.account("a").cash = 5_000_000; // player earns elsewhere
        e.bank().repay("a");
        assertEquals(5_000_000 - 1_080_000, e.account("a").cash);
        assertEquals(fundsAfterTake + 1_080_000, startFunds(e));
        assertEquals("repaid", e.state.loans.getFirst().status);
        // Repaid loan no longer counts as active; a fresh loan may be taken.
        e.bank().take("a", 250_000, 48);
        assertEquals(1, e.state.loans.stream().filter(l -> l.status.equals("open")).count());
    }
    @Test void automaticCollectionAtDueHour() {
        var e = quiet(); e.account("a");
        e.bank().take("a", 250_000, 48);
        e.account("a").cash = 600_000; // can pay 260 000 owed
        for (int i = 0; i < 48; i++) e.advanceHour();
        assertEquals("repaid", e.state.loans.getFirst().status);
        assertEquals(600_000 - 260_000, e.account("a").cash);
    }
    @Test void insufficientAtDueBecomesOverdueThenSeizesMailboxGoods() {
        var e = quiet(); e.account("a");
        long id = e.bank().take("a", 250_000, 48);
        // Borrower earns nothing and holds market goods the guild can seize.
        var a = e.account("a"); a.cash = 0; a.mailbox.put(WHEAT, 500);
        for (int i = 0; i < 48; i++) e.advanceHour();
        var loan = e.state.loans.stream().filter(l -> l.id == id).findFirst().orElseThrow();
        assertEquals("overdue", loan.status);
        assertEquals(TradeMath.roundedCharge(250_000, .04) + TradeMath.roundedCharge(250_000, .05), loan.interest); // 4% flat + 5% penalty
        for (int i = 0; i < 24; i++) e.advanceHour();
        loan = e.state.loans.stream().filter(l -> l.id == id).findFirst().orElseThrow();
        assertEquals("defaulted", loan.status);
        int left = a.mailbox.getOrDefault(WHEAT, 0);
        assertTrue(left < 500, "expected seizure, left=" + left); // debt (272 500) dwarfs 500 wheat seized fully
        // A defaulted borrower may take a new loan (the loss is already realised).
        a.cash = 100_000; // earns again before borrowing more
        e.bank().take("a", 250_000, 48);
        assertEquals(1, e.state.loans.stream().filter(l -> l.status.equals("open")).count());
    }
    @Test void seizeNeverTakesAUnitWorthMoreThanTheDebt() {
        var e = quiet(); e.account("a");
        e.bank().take("a", 250_000, 48);
        var a = e.account("a"); a.cash = 0; a.mailbox.put(IRON, 1); // one 8.50 unit; seized (unit price ≤ remaining debt), remainder forgiven
        for (int i = 0; i < 72; i++) e.advanceHour();
        var loan = e.state.loans.stream().filter(l -> l.owner.equals("a")).findFirst().orElseThrow();
        assertEquals("defaulted", loan.status);
        assertFalse(a.mailbox.containsKey(IRON));
        assertEquals(1, e.state.loans.size()); // pruneSettled keeps one settled loan
    }
    @Test void migrationFromSchema4AddsEmptyLoansAndPreservesAssets() throws Exception {
        var e = quiet(); var a = e.account("a"); a.cash = 123_456; a.mailbox.put(WHEAT, 7);
        var json = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        json.addProperty("schema", 4);
        json.remove("loans");json.remove("guildStats");
        json.getAsJsonObject("accounts").entrySet().forEach(en -> {var ao=en.getValue().getAsJsonObject();ao.remove("reputation");ao.remove("stats");ao.remove("deedsMask");});
        if (json.has("contracts")) json.getAsJsonArray("contracts").forEach(ct -> ct.getAsJsonObject().remove("bulk"));
        var loaded = new MarketEngine(e.config, StateJson.decode(json.toString()));
        assertEquals(8, loaded.state.schema);
        assertTrue(loaded.state.loans.isEmpty());
        assertEquals(MarketStore.GSON.toJson(a), MarketStore.GSON.toJson(loaded.account("a")));
        loaded.validateState();
    }
    @Test void strictJsonGatesLoans() throws Exception {
        var e = quiet(); e.bank().take("a", 250_000, 48);
        String good = MarketStore.GSON.toJson(e.state);
        // valid: schema 7 with loans round-trips
        assertEquals(8, StateJson.decode(good).schema);
        // smuggle loans into schema 4
        var four = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject(); four.addProperty("schema", 4);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(four.toString()));
        // bad status
        var bad = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        bad.getAsJsonArray("loans").get(0).getAsJsonObject().addProperty("status", "в долгах");
        assertThrows(java.io.IOException.class, () -> StateJson.decode(bad.toString()));
        // due before takenAt
        var rev = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        var l = rev.getAsJsonArray("loans").get(0).getAsJsonObject(); l.addProperty("takenAt", 500); l.addProperty("due", 10);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(rev.toString()));
        // schema 9 rejected (unknown)
        var unknown = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject(); unknown.addProperty("schema", 9);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(unknown.toString()));
    }
    @Test void rngStreamUnaffectedByLoanBooking() {
        var a = quiet(); var b = quiet();
        a.bank().take("a", 250_000, 48); b.bank().take("b", 250_000, 96);
        for (int i = 0; i < 30; i++) { a.advanceHour(); b.advanceHour(); }
        // Identical wall-clock evolution ⇒ identical quotes for both worlds (loan logic draws no RNG).
        assertEquals(MarketStore.GSON.toJson(a.state.quotes), MarketStore.GSON.toJson(b.state.quotes));
    }
    @Test void fullLifecycleEndToEnd() {
        var e = quiet(); e.account("a");
        e.bank().take("a", 250_000, 48);
        e.account("a").cash += 500_000; // sells goods to NPC would do the same
        for (int i = 0; i < 47; i++) e.advanceHour();
        assertEquals("open", e.state.loans.getFirst().status);
        e.advanceHour();
        assertEquals("repaid", e.state.loans.getFirst().status);
        e.validateState();
    }
}
