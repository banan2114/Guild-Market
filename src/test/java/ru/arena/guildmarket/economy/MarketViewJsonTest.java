package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.MarketStore;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** The v11 projection travels as a GSON record; the client deserializes it with the same instance.
 * Round-trip must survive byte-exact field mapping, including the new v11 «Дело жизни» mask. */
class MarketViewJsonTest {
    private MarketView.Analytics analytics() {
        return new MarketView.Analytics(
            new MarketView.AnalyticsTotals(100, 1, 2, 500, 3, 4, 900, 2, 5, 45, 6, 7, 1000, 1, 2, 1, 0, 200, 50, 10, 0, 1444),
            List.of(new MarketView.GoodAnalytics("minecraft:wheat", 2, 5, 100, 900)),
            List.of(new MarketView.GuildSectorFlows("farm", 500, 1000, 50, 200, 0)),
            750_000, 1000);
    }
    private MarketView v11() {
        return new MarketView(7, 48, 500_000, "headline", "msg", false,
            true, true, .02, .05, 1200, 600, 750_000, 16, 72,
            List.of(), List.of(), List.of(), List.of("журнал"),
            List.of(new MarketView.ContractRow(900, "minecraft:wheat", "farm", 192, 32, 115, 88, true, true)),
            true, 72, 40, true, true, "новости события",
            true, 250_000L, 1_000_000L,
            List.of(new MarketView.LoanRow(1, 250_000, 20_000, 2_500, 0, 48, "farm", "open")),
            Map.of("farm", 120, "mine", 20), 2, false, analytics(), 0b10101010L);
    }
    @Test void v11ViewSurvivesGsonRoundTrip() {
        MarketView view = v11();
        String json = MarketStore.GSON.toJson(view);
        for (String key : List.of("reputation", "bankRebatePp", "bankFeeWaived", "bulk", "loans", "analytics", "topGoods", "guild", "paidLots", "netCashFlow", "deeds"))
            assertTrue(json.contains("\"" + key + "\""), "missing key in projection JSON: " + key);
        assertTrue(json.replaceAll("\\s+", "").contains("\"bankRebatePp\":2"), "rebate value lost");
        MarketView back = MarketStore.GSON.fromJson(json, MarketView.class);
        assertEquals(view, back);
        assertEquals(120, back.reputation().get("farm"));
        assertEquals(2, back.bankRebatePp());
        assertFalse(back.bankFeeWaived());
        assertTrue(back.contracts().getFirst().bulk());
        assertTrue(back.contracts().getFirst().accepted());
        assertEquals(1, back.loans().size());
        assertEquals(1444, back.analytics().totals().netCashFlow());
        assertEquals(200, back.analytics().totals().bankInterestPaid());
        assertEquals(750_000, back.analytics().paidLots());
        assertEquals(1, back.analytics().topGoods().size());
        assertEquals("minecraft:wheat", back.analytics().topGoods().getFirst().id());
        assertEquals(1, back.analytics().guild().size());
        assertEquals("farm", back.analytics().guild().getFirst().sector());
        assertEquals(0b10101010L, back.deeds());
    }
    @Test void legacyCompatConstructorStillProducesV11Shape() {
        var view = new MarketView(1, 0, 0, "", "", false, true, true, .02, .05, 1200, 0, 0, 16, 72,
            List.of(), List.of(), List.of(), List.of());
        String json = MarketStore.GSON.toJson(view);
        MarketView back = MarketStore.GSON.fromJson(json, MarketView.class);
        assertEquals(view, back);
        assertEquals(Map.of(), back.reputation());
        assertEquals(0, back.bankRebatePp());
        assertFalse(back.bankFeeWaived());
        assertTrue(back.contracts().isEmpty());
        assertEquals(MarketView.Analytics.EMPTY, back.analytics());
        assertEquals(0, back.analytics().totals().netCashFlow());
        assertEquals(0L, back.deeds());
    }
}
