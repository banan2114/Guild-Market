package ru.arena.guildmarket.economy;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MarketEngineTest {
    private static final String WHEAT = "minecraft:wheat", DIAMOND = "minecraft:diamond";
    private MarketEngine fresh() { return new MarketEngine(new MarketConfig(), new MarketState()); }
    private MarketEngine quiet() {
        var c = new MarketConfig(); c.npcListings = false; c.volatility = 0;
        return new MarketEngine(c, new MarketState());
    }
    @Test void startsWithVirtualListingsAndSingleStartingGrant() {
        var e = fresh(); assertFalse(e.state.offers.isEmpty());
        // Living shelves: depth varies by good (usually 1–2, sometimes an empty shelf); never above 2 per good in a fresh world.
        assertTrue(e.state.offers.size() <= e.config.goods.size() * 2);
        // Deterministic seed: identical fresh engine produces an identical initial market.
        var again = fresh();
        assertEquals(e.state.offers.size(), again.state.offers.size());
        assertEquals(50_000, e.account("a").cash);
        e.account("a").cash -= 1;
        assertEquals(49_999, e.account("a").cash);
        assertEquals(50_000, e.account("b").cash);
    }
    @Test void favoritesAreCappedAtServerLimit() {
        // Каталог по умолчанию ровно 128 товаров: чтобы лимит мог сработать, берём расширенный.
        var c = new MarketConfig();
        var goods = new ArrayList<>(c.goods);
        for (int i = 0; i < 10; i++) goods.add(new MarketConfig.Good("minecraft:gm_test_item_" + i, "Тест " + i, "farm", 100, 8));
        c.goods = goods;
        var e = new MarketEngine(c, new MarketState());
        var a = e.account("a");
        for (int i = 0; i < 128; i++) e.favorite("a", e.config.goods.get(i).id(), true);
        assertEquals(128, a.favorites.size());
        String extra = e.config.goods.stream().map(MarketConfig.Good::id).filter(id -> !a.favorites.contains(id)).findFirst().orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> e.favorite("a", extra, true));
        // снятие и повторное добавление остаются доступны при заполненном списке
        e.favorite("a", a.favorites.get(0), false);
        e.favorite("a", extra, true);
        assertEquals(128, a.favorites.size());
        e.validateState();
    }
    @Test void listingEscrowsCountAndChargesExactFee() {
        var e = fresh(); var o = e.list("a", WHEAT, 16, 120);
        assertEquals(16, o.count); assertEquals(50_000 - 39, e.account("a").cash);
        assertEquals(72, o.expires); assertEquals(1, e.state.orders.size());
    }
    @Test void failedListingDoesNotChargeAnything() {
        var e = fresh(); var a = e.account("a");
        assertThrows(IllegalArgumentException.class, () -> e.list("a", WHEAT, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> e.list("a", WHEAT, 65, 100));
        assertThrows(IllegalArgumentException.class, () -> e.list("a", WHEAT, 1, Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> e.list("a", "minecraft:bedrock", 1, 100));
        a.cash = 0;
        assertThrows(IllegalArgumentException.class, () -> e.list("a", WHEAT, 1, 100));
        assertEquals(0, a.cash); assertTrue(e.state.orders.isEmpty());
    }
    @Test void activeOrderLimitCannotBeBypassed() {
        var e = quiet();
        for (int i = 0; i < 16; i++) e.list("a", WHEAT, 1, 100);
        long before = e.account("a").cash;
        assertThrows(IllegalArgumentException.class, () -> e.list("a", WHEAT, 1, 100));
        assertEquals(before, e.account("a").cash);
    }
    @Test void onlyOwnerCanCancelAndEscrowCannotBeClaimedTwice() {
        var e = quiet(); var o = e.list("a", WHEAT, 16, 100); long cash = e.account("a").cash;
        assertThrows(IllegalArgumentException.class, () -> e.cancel("b", o.id));
        e.cancel("a", o.id);
        assertEquals(cash, e.account("a").cash);
        assertEquals(16, e.account("a").mailbox.get(WHEAT));
        assertThrows(IllegalArgumentException.class, () -> e.cancel("a", o.id));
        e.acknowledgeMail("a", WHEAT, 6);
        assertEquals(10, e.account("a").mailbox.get(WHEAT));
        assertThrows(IllegalArgumentException.class, () -> e.acknowledgeMail("a", WHEAT, 11));
        e.acknowledgeMail("a", WHEAT, 10);
        assertFalse(e.account("a").mailbox.containsKey(WHEAT));
        assertThrows(IllegalArgumentException.class, () -> e.acknowledgeMail("a", WHEAT, 1));
    }
    @Test void buyerFillsCheapOrdersPartiallyAndChargesTax() {
        var e = quiet(); var o = e.list("a", WHEAT, 64, 100);
        long before = e.account("a").cash;
        e.advanceHour();
        int sold = 64 - o.count;
        assertTrue(sold > 0 && sold < 64);
        long gross = sold * 100L;
        assertEquals(before + gross - (long)Math.ceil(gross * .05), e.account("a").cash);
        assertEquals(e.config.buyerBudget - gross, e.state.buyerFunds);
    }
    @Test void overpricedOrdersExpireAndReturnUnsoldItems() {
        var e = quiet(); var o = e.list("a", WHEAT, 64, 2400);
        long before = e.account("a").cash;
        for (int i = 0; i < 72; i++) e.advanceHour();
        assertTrue(e.state.orders.isEmpty());
        assertEquals(64, e.account("a").mailbox.get(WHEAT));
        assertEquals(before, e.account("a").cash);
    }
    @Test void buyersCanBeDisabledIndependently() {
        var e = quiet(); e.config.npcBuyers = false;
        var o = e.list("a", WHEAT, 12, 1);
        for (int i = 0; i < 10; i++) e.advanceHour();
        assertEquals(12, o.count); assertTrue(e.state.offers.isEmpty());
    }
    @Test void npcCompetitorsConsumeSameDemandPool() {
        var e = quiet(); e.config.npcListings = true;
        var order = e.list("a", WHEAT, 64, 110);
        var offer = new MarketState.Offer(); offer.id = e.state.nextId++; offer.item = WHEAT;
        offer.count = 64; offer.unitPrice = 90; offer.seller = "Competitor"; offer.expires = 10;
        e.state.offers.add(offer);
        e.advanceHour();
        assertEquals(64, order.count); assertTrue(offer.count < 64);
    }
    @Test void buyRequiresMoneyAndCannotDuplicateConsumedOffer() {
        var e = fresh(); var o = e.state.offers.getFirst();
        var a = e.account("a"); long before = a.cash; int n = o.count;
        e.buy("a", o.id, n);
        assertEquals(before - o.unitPrice * n, a.cash);
        assertEquals(n, a.mailbox.get(o.item));
        assertThrows(IllegalArgumentException.class, () -> e.buy("a", o.id, 1));
        var d = e.state.offers.stream().filter(v -> v.id != o.id).findFirst().orElseThrow();
        a.cash = 0;
        assertThrows(IllegalArgumentException.class, () -> e.buy("a", d.id, 1));
        assertFalse(a.mailbox.containsKey(DIAMOND));
    }
    @Test void staleOrDisabledOffersAreRejected() {
        var e = fresh(); var o = e.state.offers.getFirst(); e.config.npcListings = false;
        assertThrows(IllegalArgumentException.class, () -> e.buy("a", o.id, 1));
        e.advanceHour(); assertTrue(e.state.offers.isEmpty());
    }
    @Test void vendorBudgetAndHourlyCapacityAreFiniteAndShared() {
        var e = quiet(); var a = e.account("a");
        e.state.guildFunds.put("farm", 100L);
        assertEquals(1, e.vendorCapacity(WHEAT));
        e.sellVendor("a", WHEAT, 1);
        assertEquals(50_084, a.cash); assertEquals(16, e.state.guildFunds.get("farm"));
        assertThrows(IllegalArgumentException.class, () -> e.sellVendor("a", WHEAT, 1));
        e.state.guildFunds.put("farm", e.config.guildBudget);
        e.sellVendor("a", WHEAT, 64); e.sellVendor("a", WHEAT, 7);
        assertEquals(0, e.vendorCapacity(WHEAT));
        e.advanceHour(); assertTrue(e.vendorCapacity(WHEAT) > 0);
        for (int i = 1; i < 24; i++) e.advanceHour();
        assertEquals(e.config.guildBudget, e.state.guildFunds.get("farm"));
    }
    @Test void bulkSellingDepressesVendorBid() {
        var e = quiet(); long price = e.vendorPrice(WHEAT);
        e.sellVendor("a", WHEAT, 32);
        assertTrue(e.vendorPrice(WHEAT) < price);
    }
    @Test void noInstantBuyThenVendorProfit() {
        var e = fresh();
        for (var o : e.state.offers) assertTrue(o.unitPrice > e.vendorPrice(o.item));
    }
    @Test void expiredLotsWaitSafelyWhenMailboxIsFull() {
        var e = quiet(); e.config.npcBuyers = false;
        var o = e.list("a", WHEAT, 64, 100); e.account("a").mailbox.put(WHEAT, 1_000_000);
        for (int i = 0; i < 72; i++) e.advanceHour();
        assertTrue(e.state.orders.contains(o));
        e.acknowledgeMail("a", WHEAT, 64); e.advanceHour();
        assertFalse(e.state.orders.contains(o)); assertEquals(1_000_000, e.account("a").mailbox.get(WHEAT));
    }
    @Test void buyingIntoFullMailDoesNotDeductCash() {
        var e = fresh(); var o = e.state.offers.getFirst(); var a = e.account("a");
        a.mailbox.put(o.item, 1_000_000); long before = a.cash; int stock = o.count;
        assertThrows(IllegalArgumentException.class, () -> e.buy("a", o.id, 1));
        assertEquals(before, a.cash); assertEquals(stock, o.count);
    }
    @Test void clockUsesTicksAndRestoresFraction() {
        var e = quiet();
        for (int i = 0; i < 1199; i++) assertFalse(e.tick());
        Gson gson = new Gson(); var restored = new MarketEngine(e.config, gson.fromJson(gson.toJson(e.state), MarketState.class));
        assertTrue(restored.tick()); assertEquals(1, restored.state.hour); assertEquals(0, restored.state.tickRemainder);
    }
    @Test void persistenceIncludesRngAndExactlyResumesMarket() {
        var e = fresh(); e.list("a", WHEAT, 64, 100);
        for (int i = 0; i < 37; i++) e.advanceHour();
        Gson gson = new Gson(); var r = new MarketEngine(e.config, gson.fromJson(gson.toJson(e.state), MarketState.class));
        for (int i = 0; i < 100; i++) { e.advanceHour(); r.advanceHour(); }
        assertEquals(gson.toJson(e.state), gson.toJson(r.state));
    }
    @Test void longRunRemainsBoundedAndCreatesEvents() {
        var e = fresh(); boolean eventSeen = false;
        for (int i = 0; i < 10_000; i++) {
            e.advanceHour(); eventSeen |= !e.state.eventSector.isEmpty();
            assertTrue(e.state.buyerFunds >= 0);
            assertTrue(e.state.offers.size() <= 512);
            for (var g : e.config.goods) {
                var q = e.quote(g.id());
                assertTrue(q.price >= g.basePrice() / 4 && q.price <= g.basePrice() * 4);
                assertTrue(q.history.size() <= 48);
                assertTrue(Double.isFinite(q.momentum));
            }
        }
        assertTrue(eventSeen);
    }
    @Test void configRejectsNanAndDuplicateOrUnboundedGoods() {
        var c = new MarketConfig(); c.volatility = Double.NaN; assertThrows(IllegalArgumentException.class, c::validate);
        c.volatility = .03; c.goods.add(c.goods.getFirst()); assertThrows(IllegalArgumentException.class, c::validate);
        c = new MarketConfig(); c.startingBalance = -1; assertThrows(IllegalArgumentException.class, c::validate);
    }
    @Test void corruptedSaveRefusesUnknownItemsAndNegativeCash() {
        var e = fresh(); e.account("a").cash = -1;
        assertThrows(IllegalArgumentException.class, () -> new MarketEngine(e.config, e.state));
        e.account("a").cash = 1; var o = e.list("a", WHEAT, 1, 1); o.item = "minecraft:bedrock";
        assertThrows(IllegalArgumentException.class, () -> new MarketEngine(e.config, e.state));
    }
    @Test void cheaperPlayerOrderGetsPriorityOverLaterExpensiveOne() {
        var e = quiet(); var cheap = e.list("a", WHEAT, 64, 90); var expensive = e.list("b", WHEAT, 64, 110);
        e.advanceHour(); assertTrue(cheap.count < 64); assertEquals(64, expensive.count);
    }
    @Test void walletOverflowPreventsVendorMutation() {
        var e = quiet(); e.account("a").cash = MarketEngine.MAX_CASH;
        long funds = e.state.guildFunds.get("farm");
        assertThrows(IllegalArgumentException.class, () -> e.sellVendor("a", WHEAT, 1));
        assertEquals(funds, e.state.guildFunds.get("farm")); assertEquals(0, e.quote(WHEAT).soldThisHour);
    }
    @Test void cancellingWithFullMailLeavesOrderIntact() {
        var e = quiet(); var o = e.list("a", WHEAT, 64, 100); e.account("a").mailbox.put(WHEAT, 1_000_000);
        assertThrows(IllegalArgumentException.class, () -> e.cancel("a", o.id));
        assertTrue(e.state.orders.contains(o)); assertEquals(64, o.count);
    }
}
