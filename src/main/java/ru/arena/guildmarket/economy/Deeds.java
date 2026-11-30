package ru.arena.guildmarket.economy;

import java.util.*;

/** «Дело жизни» — одна большая цепочка целей: восемь глав к званию «Фактор гильдий».
 * Все главы — чистые функции уже существующего состояния (счётчики «Аналитики», репутация):
 * новых счётчиков нет, единственное новое сохраняемое поле — bitmask закрытых глав
 * (schema 8, `Account.deedsMask`, биты 0..7). Без RNG; глава закрывается при первом
 * срабатывании условия (проверка — раз в рыночный час в advanceHour, после банка).
 *
 * <p>Глава 1–7 дают +5 к репутации профильной гильдии (всего +35 за цепочку, распределены
 * farm/mine/build/wild = +10/+10/+10/+5 — скромно по сравнению с работой на гильдии).
 * Финальная глава «Фактор гильдий» даёт банковскую привилегию: банк считает вас на ранг
 * выше (скидка по процентам как за ранг выше, снятие комиссии доступно уже на «Своём»),
 * плюс звание и запись в журнале. Ничего сверх банковских скидок и репутации не выдаётся. */
public final class Deeds {
    public static final int FIRST_ORDER = 0, FIRST_LOT = 1, HONEST_LOAN = 2, TURNOVER = 3,
        ACQUAINTANCE = 4, CHARTER = 5, CLEAN_SHEET = 6, FACTOR = 7;
    /** Битовая маска финальной главы. */
    public static final long FACTOR_MASK = 1L << FACTOR;
    public static final long ALL_MASK = (1 << 8) - 1L;
    /** Пороги — в копейках; общие для сервера и клиента. */
    public static final long TURNOVER_SPENT = 25_000_000L;   // 250 000 кр. закупок у NPC за всё время
    public static final long CONTRACT_EARNED = 50_000_000L;  // 500 000 кр. заработано на контрактах
    public static final long ACQUAINTANCE_POINTS = Reputation.THRESHOLDS[1]; // 20 («Знакомый»)
    public static final long FACTOR_POINTS = Reputation.THRESHOLDS[2]; // 60 («Свой»)

    /** Одна глава. {@code themeSector} — куда идут +5 награды (пусто у финальной главы). */
    public record Chapter(int bit, String id, String title, String themeSector, String requirement, String reward, boolean finalChapter) {}

    private static final List<Chapter> CHAPTERS = List.of(
        new Chapter(FIRST_ORDER, "first_order", "Первый чек", "farm", "Получить выплату за любой контракт", "+5 к Земледелию", false),
        new Chapter(FIRST_LOT, "first_lot", "Свой лоток", "mine", "Завершить продажу хотя бы одного лота", "+5 к Шахтам", false),
        new Chapter(HONEST_LOAN, "honest_loan", "Слово дороже денег", "build", "Погасить хотя бы один кредит", "+5 к Строительству", false),
        new Chapter(TURNOVER, "turnover", "Оборот не для вида", "wild", "Закупиться у NPC на 250 000 кр. за всё время", "+5 к Экспедициям", false),
        new Chapter(ACQUAINTANCE, "acquaintance", "Свой среди чужих", "farm", "Ранг «Знакомый» (20 очков) во всех четырёх гильдиях", "+5 к Земледелию", false),
        new Chapter(CHARTER, "charter", "По уставу", "mine", "Заработать на контрактах 500 000 кр. за всё время", "+5 к Шахтам", false),
        new Chapter(CLEAN_SHEET, "clean_sheet", "Долговая дисциплина", "build", "Погасить 3 кредита (в срок или досрочно)", "+5 к Строительству", false),
        new Chapter(FACTOR, "factor", "Фактор гильдий", "", "Ранг «Свой» (60 очков) во всех четырёх гильдиях", "Банк считает вас на ранг выше", true));

    public static List<Chapter> chapters() { return CHAPTERS; }
    public static int claimedCount(long mask) { return Long.bitCount(mask & ALL_MASK); }

    /** Прогресс главы для UI. Чистая функция: счётчики «Аналитики» и репутация, ничего не мутируется. */
    public record Progress(long current, long target, boolean done) {}
    public static Progress progress(int bit, MarketState.AccountStats s, Map<String, Integer> reputation) {
        if (s == null) return new Progress(0, 1, false);
        return compute(bit, s.contractsCompleted, s.earnedLotsCount, s.loansRepaid, s.spentOffers, s.earnedContracts, reputation);
    }
    /** То же для сетевой проекции (AnalyticsTotals вместо AccountStats) — клиент не видит серверных типов. */
    public static Progress progress(int bit, MarketView.AnalyticsTotals t, Map<String, Integer> reputation) {
        if (t == null) return new Progress(0, 1, false);
        return compute(bit, t.contractsCompleted(), t.earnedLotsCount(), t.loansRepaid(), t.spentOffers(), t.earnedContracts(), reputation);
    }
    private static Progress compute(int bit, long contractsCompleted, long earnedLotsCount, long loansRepaid, long spentOffers, long earnedContracts, Map<String, Integer> reputation) {
        var rep = reputation == null ? Map.<String, Integer>of() : reputation;
        return switch (bit) {
            case FIRST_ORDER -> new Progress(Math.min(contractsCompleted, 1), 1, contractsCompleted >= 1);
            case FIRST_LOT -> new Progress(Math.min(earnedLotsCount, 1), 1, earnedLotsCount >= 1);
            case HONEST_LOAN -> new Progress(Math.min(loansRepaid, 1), 1, loansRepaid >= 1);
            case TURNOVER -> new Progress(Math.min(spentOffers, TURNOVER_SPENT), TURNOVER_SPENT, spentOffers >= TURNOVER_SPENT);
            case ACQUAINTANCE -> { long n = 0; for (String sec : Reputation.SECTORS) if (rep.getOrDefault(sec, 0) >= ACQUAINTANCE_POINTS) n++; yield new Progress(n, Reputation.SECTORS.size(), n >= Reputation.SECTORS.size()); }
            case CHARTER -> new Progress(Math.min(earnedContracts, CONTRACT_EARNED), CONTRACT_EARNED, earnedContracts >= CONTRACT_EARNED);
            case CLEAN_SHEET -> new Progress(Math.min(loansRepaid, 3), 3, loansRepaid >= 3);
            case FACTOR -> { long n = 0; for (String sec : Reputation.SECTORS) if (rep.getOrDefault(sec, 0) >= FACTOR_POINTS) n++; yield new Progress(n, Reputation.SECTORS.size(), n >= Reputation.SECTORS.size()); }
            default -> new Progress(0, 1, false);
        };
    }

    /** Глава закрыта, если маска это знает или условие выполнено прямо сейчас. */
    public static boolean satisfied(int bit, MarketState.AccountStats s, Map<String, Integer> reputation) {
        return progress(bit, s, reputation).done();
    }

    /** Банковский бонус финальной главы: +1 псевдоранг для скидок (клампится потребляющими функциями). */
    public static int bankBonus(MarketState.Account a) {
        return a != null && (a.deedsMask & FACTOR_MASK) != 0L ? 1 : 0;
    }

    private final MarketEngine e;
    public Deeds(MarketEngine engine) { e = engine; }

    /** Закрыть все ставшие доступными главы у аккаунта. Идемпотентно; без RNG; зовётся из advanceHour. */
    public void refresh(String owner, MarketState.Account a) {
        if (a == null || a.stats == null) return;
        if ((a.deedsMask & ALL_MASK) == ALL_MASK) return;
        for (var c : CHAPTERS) {
            long bit = 1L << c.bit();
            if ((a.deedsMask & bit) != 0) continue;
            if (!satisfied(c.bit(), a.stats, a.reputation)) continue;
            a.deedsMask |= bit;
            if (c.finalChapter()) {
                e.log(a, "Дело жизни завершено: «Фактор гильдий». Банк считает вас на ранг выше в любой гильдии.");
                e.pushPersonal(owner, "Дело жизни завершено: вы «Фактор гильдий». Банк считает вас на ранг выше.");
            } else {
                Reputation.adjust(a, c.themeSector(), 5, e);
                e.log(a, "Дело жизни: глава «" + c.title() + "» закрыта. Награда: +5 («" + MarketEngine.sectorName(c.themeSector()) + "»).");
                e.pushPersonal(owner, "Дело жизни: глава «" + c.title() + "» закрыта. +5 к гильдии «" + MarketEngine.sectorName(c.themeSector()) + "».");
            }
        }
    }
}
