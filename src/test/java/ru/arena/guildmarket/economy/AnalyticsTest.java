package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Stage 8 «Аналитика»: counters accrue on every money path, survive round-trips,
 * and reject corrupt ledgers. Money is counted in кopейки; nothing here consumes RNG. */
class AnalyticsTest {
    private static final String WHEAT = "minecraft:wheat";
    private static final String IRON = "minecraft:iron_ingot";

    private MarketEngine fresh() { var c = new MarketConfig(); c.volatility = 0; return new MarketEngine(c, new MarketState()); }
    private MarketEngine quiet() { var c = new MarketConfig(); c.volatility = 0; c.npcListings = false; return new MarketEngine(c, new MarketState()); }

    @Test void buyIncrementsSpendAndPerGoodCounters() {
        var e = fresh(); var a = e.account("a");
        var offer = e.state.offers.getFirst(); String boughtItem = offer.item;
        a.cash = 100_000_000;
        e.buy("a", offer.id, 1);
        assertEquals(offer.unitPrice, a.stats.spentOffers);
        assertEquals(1, a.stats.spentOffersCount);
        assertEquals(1, a.stats.spentOffersUnits);
        assertEquals(offer.unitPrice, a.stats.goods.get(boughtItem).spent);
        assertEquals(1, a.stats.goods.get(boughtItem).unitsBought);
    }

    @Test void vendorSaleCountsEarningsAndGuildPayout() {
        var e = fresh(); var a = e.account("a");
        long gross = e.sellVendor("a", WHEAT, 4);
        assertTrue(gross > 0);
        assertEquals(gross, a.stats.earnedVendor);
        assertEquals(1, a.stats.earnedVendorCount);
        assertEquals(4, a.stats.earnedVendorUnits);
        assertEquals(gross, a.stats.goods.get(WHEAT).earned);
        assertEquals(gross, e.state.guildStats.sectors.get("farm").paidVendor);
    }

    @Test void npcLotSaleCountsNetTaxAndBuyerBudgetFlow() {
        var e = quiet(); e.list("a", WHEAT, 64, 100);
        var a = e.account("a");
        e.advanceHour();
        var sales = e.drainSales();
        long net = sales.stream().mapToLong(SaleNotifications.Sale::net).sum();
        assertTrue(e.account("a").stats.earnedLotsCount >= 1);
        assertTrue(a.stats.taxesPaid > 0, "налог с продажи через лот должен быть учтён");
        assertEquals(net, a.stats.earnedLots);
        assertEquals(sales.stream().mapToLong(SaleNotifications.Sale::count).sum(), a.stats.earnedLotsUnits);
        assertTrue(e.state.guildStats.paidLots >= net, "покупки NPC у игрока идут из бюджета покупателей");
    }

    @Test void listingFeeAccrues() {
        var e = quiet(); e.list("a", WHEAT, 8, 1000);
        var a = e.account("a");
        assertEquals(1, a.stats.lotsListed);
        assertEquals(e.fee(1000L * 8), a.stats.listingFeesPaid);
    }

    @Test void contractDeliveryAccruesEarningsGuildFlowAndCompletion() {
        var e = fresh(); var c = e.state.contracts.stream().filter(v -> !v.bulk).findFirst().orElseThrow();
        e.contracts().accept("a", c.id);
        long pay = 0;
        while (true) {
            int remaining = c.count - c.delivered;
            if (remaining <= 0) break;
            int batch = Math.min(64, remaining);
            pay += e.contracts().deliver("a", c.id, c.item, batch, c.unitPrice);
        }
        var a = e.account("a");
        assertEquals(pay, a.stats.earnedContracts);
        assertEquals(1, a.stats.contractsCompleted);
        assertEquals(pay, e.state.guildStats.sectors.get(c.sector).paidContracts);
    }

    @Test void bankTakeAccruesFeeAndGuildReceipt() {
        var e = fresh(); var a = e.account("a"); a.cash = 100_000_000;
        e.bank().take("a", 250_000, 48);
        var loan = e.state.loans.getFirst();
        assertEquals(1, a.stats.loansTaken);
        assertEquals(loan.fee, a.stats.bankFeesPaid);
        assertTrue(a.stats.bankFeesPaid > 0);
        assertEquals(loan.fee, e.state.guildStats.sectors.get(loan.sector).bankFeesReceived);
    }

    @Test void bankRepayAccruesExactInterestAndGuildReceipt() {
        var e = fresh(); var a = e.account("a"); a.cash = 100_000_000;
        e.bank().take("a", 250_000, 48);
        var loan = e.state.loans.getFirst();
        a.cash = 100_000_000;
        e.bank().repay("a");
        assertEquals(1, a.stats.loansRepaid);
        assertEquals(loan.interest, a.stats.bankInterestPaid); // no penalty yet
        assertEquals(loan.interest, e.state.guildStats.sectors.get(loan.sector).bankInterestReceived);
    }

    @Test void bankOverdueCountsPenaltyOnceAndDefaultCountsSeizureAndWriteoff() {
        var e = fresh(); var a = e.account("a");
        a.cash = 10_000; // хватит на комиссию, но не на погашение в срок
        a.mailbox.put(IRON, 4);
        e.bank().take("a", 250_000, 24);
        var loan = e.state.loans.getFirst();
        a.cash = 0;
        for (int i = 0; i < 24; i++) e.advanceHour(); // срок вышел → просрочка
        assertEquals("overdue", loan.status);
        long penalty = loan.penalty;
        assertTrue(penalty > 0);
        assertEquals(penalty, a.stats.bankPenaltiesPaid);
        for (int i = 0; i < 24; i++) e.advanceHour(); // грейс истёк → невозврат
        assertEquals("defaulted", loan.status);
        assertEquals(1, a.stats.loansDefaulted);
        assertTrue(a.stats.seizedLosses >= 0);
        long owed = loan.principal + loan.interest;
        assertEquals(owed - a.stats.seizedLosses, e.state.guildStats.sectors.get(loan.sector).writtenOff);
    }

    @Test void resetAnalyticsWipesLedgersButKeepsAssets() {
        var e = fresh(); var a = e.account("a");
        e.sellVendor("a", WHEAT, 2); e.list("a", WHEAT, 1, 500);
        long cashBefore = a.cash; boolean mailBefore = a.mailbox.containsKey(WHEAT);
        e.resetAnalytics("a");
        assertEquals(0, a.stats.earnedVendor);
        assertEquals(0, a.stats.listingFeesPaid);
        assertTrue(a.stats.goods.isEmpty());
        assertEquals(0, e.state.guildStats.paidLots);
        for (var f : e.state.guildStats.sectors.values()) {
            assertEquals(0, f.paidVendor); assertEquals(0, f.paidContracts);
            assertEquals(0, f.bankFeesReceived); assertEquals(0, f.bankInterestReceived); assertEquals(0, f.writtenOff);
        }
        assertEquals(cashBefore, a.cash);
        assertEquals(mailBefore, a.mailbox.containsKey(WHEAT)); // почта не тронута
    }

    @Test void decodeRejectsStatsGuildStatsAndPenaltyInOldSchemas() throws Exception {
        var e = fresh(); e.account("a");
        var json = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        // stats present under schema 6
        var s6 = json.deepCopy(); s6.addProperty("schema", 6); s6.remove("guildStats");
        s6.getAsJsonObject("accounts").entrySet().forEach(en -> en.getValue().getAsJsonObject().remove("deedsMask"));
        if (s6.has("loans")) s6.getAsJsonArray("loans").forEach(l -> l.getAsJsonObject().remove("penalty"));
        assertThrows(java.io.IOException.class, () -> StateJson.decode(s6.toString()));
        // guildStats present under schema 6
        var s6b = json.deepCopy(); s6b.addProperty("schema", 6);
        s6b.getAsJsonObject("accounts").entrySet().forEach(en -> { en.getValue().getAsJsonObject().remove("stats"); en.getValue().getAsJsonObject().remove("deedsMask"); });
        if (s6b.has("loans")) s6b.getAsJsonArray("loans").forEach(l -> l.getAsJsonObject().remove("penalty"));
        assertThrows(java.io.IOException.class, () -> StateJson.decode(s6b.toString()));
        // penalty present under schema 6
        e.bank().take("a", 250_000, 24);
        var s6c = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject(); s6c.addProperty("schema", 6);
        s6c.getAsJsonObject("accounts").entrySet().forEach(en -> { en.getValue().getAsJsonObject().remove("stats"); en.getValue().getAsJsonObject().remove("deedsMask"); });
        s6c.remove("guildStats");
        assertThrows(java.io.IOException.class, () -> StateJson.decode(s6c.toString()));
    }

    @Test void migrationFromSchema6AddsEmptyLedgersAndPreservesAssets() throws Exception {
        var e = fresh(); var a = e.account("a"); a.cash = 123_456; a.mailbox.put(WHEAT, 7); a.reputation.put("farm", 25);
        var json = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        json.addProperty("schema", 6);
        json.remove("guildStats");
        json.getAsJsonObject("accounts").entrySet().forEach(en -> { var ao = en.getValue().getAsJsonObject(); ao.remove("stats");ao.remove("deedsMask"); });
        if (json.has("loans")) json.getAsJsonArray("loans").forEach(l -> l.getAsJsonObject().remove("penalty"));
        var loaded = new MarketEngine(e.config, StateJson.decode(json.toString()));
        assertEquals(8, loaded.state.schema);
        var a2 = loaded.account("a");
        assertEquals(123_456, a2.cash); assertEquals(7, a2.mailbox.get(WHEAT)); assertEquals(25, Reputation.points(a2, "farm"));
        assertEquals(0, a2.stats.spentOffers); assertTrue(a2.stats.goods.isEmpty());
        assertEquals(4, loaded.state.guildStats.sectors.size());
        for (var f : loaded.state.guildStats.sectors.values()) assertEquals(0, f.paidVendor);
        loaded.validateState();
    }

    @Test void projectionNetAndTopGoodsAreConsistent() {
        var e = fresh(); var a = e.account("a");
        e.sellVendor("a", WHEAT, 2);
        var view = Analytics.project(e.state, "a");
        assertEquals(a.stats.earnedVendor, view.totals().earnedVendor());
        long expectNet = a.stats.earnedVendor + a.stats.earnedLots + a.stats.earnedContracts
            - a.stats.spentOffers - a.stats.listingFeesPaid - a.stats.taxesPaid
            - a.stats.bankInterestPaid - a.stats.bankFeesPaid - a.stats.bankPenaltiesPaid;
        assertEquals(expectNet, view.totals().netCashFlow());
        assertTrue(view.topGoods().size() <= 5);
        assertEquals(Map.of("mine", 0L, "build", 0L, "wild", 0L, "farm", 0L).keySet(),
            new LinkedHashSet<>(view.guild().stream().map(MarketView.GuildSectorFlows::sector).toList()));
    }

    @Test void determinismUnaffectedByAnalytics() {
        var a = quiet(); var b = quiet();
        a.account("x"); b.account("x");
        for (int i = 0; i < 48; i++) { a.advanceHour(); b.advanceHour(); }
        assertEquals(MarketStore.GSON.toJson(a.state), MarketStore.GSON.toJson(b.state));
    }
}
