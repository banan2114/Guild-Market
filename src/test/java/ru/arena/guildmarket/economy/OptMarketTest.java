package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Wholesale («опт») lots and market-age progression: shelves deepen and bulk lots appear
 * in mature/veteran worlds; opt lots are for «Знакомый+» reputation and never snipe NPC demand;
 * tier-ups and long-event deadlines push chat news through drainNews(). */
class OptMarketTest {
    private static final String WHEAT = "minecraft:wheat";

    private MarketEngine engine() {
        var c = new MarketConfig(); c.volatility = 0; c.longEventsEnabled = false; c.warehousesEnabled = false;
        return new MarketEngine(c, new MarketState());
    }
    private MarketState.Offer optOffer(MarketEngine e, String item) {
        var o = new MarketState.Offer();
        o.id = e.state.nextId++; o.item = item; o.seller = "Северный караван" + MarketEngine.OPT_SUFFIX;
        o.unitPrice = 10; o.count = 48; o.expires = e.state.hour + 24;
        e.state.offers.add(o); return o;
    }

    @Test void optLotIsRefusedForNeutralBuyerAndSoldToAcquaintance() {
        var e = engine(); e.config.npcListings = true;
        var opt = optOffer(e, WHEAT);
        var a = e.account("a");
        var ex = assertThrows(IllegalArgumentException.class, () -> e.buy("a", opt.id, 1));
        assertTrue(ex.getMessage().contains("опт") || ex.getMessage().contains("Оптовый"));
        assertEquals(48, opt.count);
        Reputation.adjust(a, "farm", 20, null); // «Знакомый» в гильдии фермеров
        long cash = a.cash;
        e.buy("a", opt.id, 16);
        assertEquals(cash - 160, a.cash);
        assertEquals(32, opt.count);
    }

    @Test void optLotsAppearInVeteranWorldAndStayBounded() {
        var e = engine();
        e.state.offers.clear();
        e.state.hour = 800; // ветеранский мир: tier 2
        e.advanceHour();
        long opt = e.state.offers.stream().filter(MarketEngine::isOptOffer).count();
        assertTrue(opt > 0, "в ветеранском мире за час должны появиться оптовые лоты");
        assertTrue(e.state.offers.size() <= 512);
        for (var o : e.state.offers) {
            assertTrue(o.count >= 1 && o.count <= 64);
            assertTrue(o.unitPrice >= 1);
            if (MarketEngine.isOptOffer(o)) assertTrue(o.count >= 32, "оптовый лот — крупная партия");
        }
    }

    @Test void freshWorldHasNoOptLots() {
        var e = engine();
        assertEquals(0, e.worldTier());
        assertTrue(e.state.offers.stream().noneMatch(MarketEngine::isOptOffer));
    }

    @Test void worldTierProgressionIsTimeBased() {
        var e = engine();
        assertEquals(0, e.worldTier());
        e.state.hour = 167; assertEquals(0, e.worldTier());
        e.state.hour = 168; assertEquals(1, e.worldTier());
        e.state.hour = 671; assertEquals(1, e.worldTier());
        e.state.hour = 672; assertEquals(2, e.worldTier());
    }

    @Test void reputationTierUpPushesOptAnnouncementNews() {
        var e = engine();
        var a = e.account("a");
        Reputation.adjust(a, "mine", 20, e);
        var news = e.drainNews();
        assertTrue(news.stream().anyMatch(l -> l.contains("Знакомый")));
        assertTrue(news.stream().anyMatch(l -> l.contains("опт")));
        assertTrue(e.drainNews().isEmpty(), "новости сливаются один раз");
    }

    @Test void longEventCompletionPushesNews() {
        var c = new MarketConfig(); c.volatility = 0; // long events enabled by default
        var e = new MarketEngine(c, new MarketState());
        var v = new MarketState.LongEvent();
        v.type = LongEvents.MINE_COLLAPSE; v.sector = "mine"; v.start = 0;
        e.state.longEvents.add(v);
        e.state.hour = LongEvents.totalHours(LongEvents.MINE_COLLAPSE); // событие завершилось
        e.longEvents().advance();
        assertTrue(e.drainNews().stream().anyMatch(l -> l.contains("восстановлена")));
        assertTrue(e.state.longEvents.isEmpty());
    }

    @Test void optGateUsesReputationOfTheGoodsSector() {
        var e = engine();
        var opt = optOffer(e, "minecraft:raw_iron"); // сектор mine
        var a = e.account("a");
        Reputation.adjust(a, "farm", 200, null); // далеко не то гильдия
        assertThrows(IllegalArgumentException.class, () -> e.buy("a", opt.id, 1));
        Reputation.adjust(a, "mine", 20, null);
        e.buy("a", opt.id, 1);
        assertEquals(47, opt.count);
    }
}
