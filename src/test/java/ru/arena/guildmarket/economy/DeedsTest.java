package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import ru.arena.guildmarket.MarketStore;
import ru.arena.guildmarket.StateJson;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** «Дело жизни»: восемь глав до «Фактора гильдий». Все главы выводятся из уже
 * существующего состояния (статистика «Аналитики», репутация); единственное новое
 * поле — битовая маска закрытых глав (schema 8). Без RNG, без повторного начисления. */
class DeedsTest {
    private MarketEngine quiet() {
        var c = new MarketConfig();
        c.npcListings = false; c.volatility = 0; c.longEventsEnabled = false; c.warehousesEnabled = false;
        return new MarketEngine(c, new MarketState());
    }

    @Test void freshAccountClosesNothingAndGetsNoReward() {
        var e = quiet();
        assertEquals(0L, e.account("a").deedsMask);
        e.deeds().refresh("a", e.account("a"));
        assertEquals(0L, e.account("a").deedsMask);
        assertTrue(e.drainPersonal().isEmpty());
    }

    @Test void firstContractClosesChapterOneWithReputationRewardAndPersonalNote() {
        var e = quiet();
        var a = e.account("a");
        a.stats.contractsCompleted = 1;
        e.deeds().refresh("a", a);
        assertEquals(1L << Deeds.FIRST_ORDER, a.deedsMask);
        assertEquals(5, Reputation.points(a, "farm"));
        var notes = e.drainPersonal();
        assertEquals(1, notes.size());
        assertEquals("a", notes.getFirst().owner());
        assertTrue(notes.getFirst().text().contains("Первый чек"));
        assertTrue(a.journal.stream().anyMatch(l -> l.contains("Дело жизни")));
    }

    @Test void refreshIsIdempotentAndNeverDoubleCounts() {
        var e = quiet();
        var a = e.account("a");
        a.stats.contractsCompleted = 1;
        e.deeds().refresh("a", a);
        e.drainPersonal(); // забираем уведомление первой главы
        e.deeds().refresh("a", a);
        e.deeds().refresh("a", a);
        assertEquals(1L << Deeds.FIRST_ORDER, a.deedsMask);
        assertEquals(5, Reputation.points(a, "farm"));
        assertTrue(e.drainPersonal().isEmpty());
        assertEquals(1, a.journal.stream().filter(l -> l.contains("Дело жизни")).count());
    }

    @Test void loanChaptersTrackRepaymentsNotOrigination() {
        var e = quiet();
        var a = e.account("a");
        a.stats.loansTaken = 5; // взятие кредитов ничего не закрывает
        e.deeds().refresh("a", a);
        assertEquals(0L, a.deedsMask & ((1L << Deeds.HONEST_LOAN) | (1L << Deeds.CLEAN_SHEET)));
        a.stats.loansRepaid = 1;
        e.deeds().refresh("a", a);
        assertEquals(1L << Deeds.HONEST_LOAN, a.deedsMask & ((1L << Deeds.HONEST_LOAN) | (1L << Deeds.CLEAN_SHEET)));
        a.stats.loansRepaid = 3;
        e.deeds().refresh("a", a);
        assertEquals(1L << Deeds.CLEAN_SHEET, a.deedsMask & (1L << Deeds.CLEAN_SHEET));
    }

    @Test void turnoverAndContractsChaptersUseAnalyticsTotals() {
        var e = quiet();
        var a = e.account("a");
        a.stats.spentOffers = Deeds.TURNOVER_SPENT - 1;
        a.stats.earnedContracts = Deeds.CONTRACT_EARNED - 1;
        e.deeds().refresh("a", a);
        assertEquals(0L, a.deedsMask & ((1L << Deeds.TURNOVER) | (1L << Deeds.CHARTER)));
        a.stats.spentOffers = Deeds.TURNOVER_SPENT;
        a.stats.earnedContracts = Deeds.CONTRACT_EARNED;
        e.deeds().refresh("a", a);
        assertEquals(1L << Deeds.TURNOVER, a.deedsMask & (1L << Deeds.TURNOVER));
        assertEquals(1L << Deeds.CHARTER, a.deedsMask & (1L << Deeds.CHARTER));
    }

    @Test void finalChapterClosesOnFourTimesSvойAndBankTreatsYouOneRankHigher() {
        var e = quiet();
        var a = e.account("a");
        for (String sec : List.of("farm", "mine", "build", "wild")) a.reputation.put(sec, 60);
        // без «Дела»: «Свой» (2) — комиссия ещё взимается, скидка −2 только с третьего ранга банка
        String sector = e.bank().preferredSector();
        assertFalse(e.bank().previewFeeWaived("a"));
        e.deeds().refresh("a", a);
        assertEquals(Deeds.FACTOR_MASK, a.deedsMask & Deeds.FACTOR_MASK);
        assertEquals(1, Deeds.bankBonus(a));
        assertTrue(e.bank().previewFeeWaived("a")); // «Свой» + дело = снятие комиссии
        var notes = e.drainPersonal();
        assertTrue(notes.stream().anyMatch(n -> n.text().contains("Фактор гильдий")));
        assertEquals(sector, e.bank().preferredSector()); // бонус не меняет выбор фондирующего сектора
    }

    @Test void bankBonusAddsOnePercentagePointBeforeTheCap() {
        var e = quiet();
        var a = e.account("a");
        a.reputation.put(e.bank().preferredSector(), 20); // «Знакомый» → −1 п.п. без дела
        long before = e.bank().previewRebatePp("a");
        a.deedsMask = Deeds.FACTOR_MASK;
        long after = e.bank().previewRebatePp("a");
        assertEquals(before + 1, after);
    }

    @Test void schemaEightMigrationAndStrictJsonBoundaries() throws Exception {
        var e = quiet(); var a = e.account("a"); a.deedsMask = 0b1010;
        String json = MarketStore.GSON.toJson(e.state);
        assertTrue(json.contains("\"deedsMask\""));
        assertTrue(((com.google.gson.JsonObject) MarketStore.GSON.toJsonTree(e.state)).getAsJsonObject("accounts").getAsJsonObject("a").get("deedsMask").getAsLong() == 10L);
        var obj = MarketStore.GSON.toJsonTree(e.state).getAsJsonObject();
        // deedsMask под схемой 7 — отклоняется
        var s7 = obj.deepCopy(); s7.addProperty("schema", 7);
        assertThrows(java.io.IOException.class, () -> StateJson.decode(s7.toString()));
        // биты сверх 7 — отклоняются
        var s8bad = obj.deepCopy(); s8bad.getAsJsonObject("accounts").entrySet().forEach(en -> en.getValue().getAsJsonObject().addProperty("deedsMask", 256));
        assertThrows(java.io.IOException.class, () -> StateJson.decode(s8bad.toString()));
        // честная миграция 7→8: маска добавляется нулевой, схема поднимается
        var s8 = obj.deepCopy(); s8.addProperty("schema", 7);
        s8.getAsJsonObject("accounts").entrySet().forEach(en -> en.getValue().getAsJsonObject().remove("deedsMask"));
        var loaded = new MarketEngine(quiet().config, StateJson.decode(s8.toString()));
        assertEquals(8, loaded.state.schema);
        assertEquals(0L, loaded.account("a").deedsMask);
    }

    @Test void advanceHourClosesChaptersAutomatically() {
        var c = new MarketConfig();
        c.npcListings = false; c.volatility = 0; c.longEventsEnabled = false; c.warehousesEnabled = false;
        var e = new MarketEngine(c, new MarketState());
        var a = e.account("a");
        a.stats.earnedLotsCount = 1;
        e.advanceHour();
        assertEquals(1L << Deeds.FIRST_LOT, a.deedsMask & (1L << Deeds.FIRST_LOT));
        assertEquals(5, Reputation.points(a, "mine"));
        e.validateState();
    }
}
