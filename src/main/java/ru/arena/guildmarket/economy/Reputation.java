package ru.arena.guildmarket.economy;

import java.util.*;

/** Stage 7 · Guild reputation. Four guilds (one per sector), five ranks. Points are a pure,
 * bounded, non-negative function of what the player actually does for a guild:
 *
 * <ul>
 * <li>Points are awarded for delivering contracts (+1 per 16 units, at least +1 per delivery)
 * and for loan repayment (+5, whichever sector funded the loan) once the loan has been
 * outstanding for at least {@code Bank.REPUTATION_MIN_HOURS} market hours.</li>
 * <li>Points are LOST for loan misconduct only: becoming overdue −2, defaulting −10. There is
 * deliberately no penalty for abandoning a contract (explicit product decision) and none for
 * failed sales, expired lots or missed board refreshes.</li>
 * <li>Points are floored at 0 and capped at 9999; no decay over time, no RNG.</li>
 * </ul>
 *
 * <p>What reputation buys (capabilities, never unbounded prices):
 * <ul>
 * <li>Rank ≥ {@link #BULK_TIER} («Свой»): permission to accept bulk contracts (крупные заказы)
 * — same unit prices, batches ×1.6 bigger, gated by reputation alone.</li>
 * <li>Bank: at issuance the interest is reduced by min(rank, 2) percentage points; at rank ≥ 3
 * the 1% issuance fee is waived. Capped rebates; nothing compounds.</li>
 * </ul>
 *
 * <p>Ranks: 0 Нейтрал · 1 Знакомый (20) · 2 Свой (60) · 3 Уважаемый (120) · 4 Легенда (200).
 */
public final class Reputation {
    public static final int CAP = 9999;
    /** Rank thresholds (points). Index == rank. */
    public static final int[] THRESHOLDS = {0, 20, 60, 120, 200};
    private static final String[] NAMES = {"Нейтрал", "Знакомый", "Свой", "Уважаемый", "Легенда"};
    /** Rank required to accept a bulk contract. */
    public static final int BULK_TIER = 2;
    /** Rank at which the bank waives the issuance fee. */
    public static final int FEE_WAIVED_TIER = 3;
    /** Bank interest rebate cap, in percentage points. */
    public static final int MAX_RATE_REBATE = 2;

    public static final List<String> SECTORS = List.of("farm", "mine", "build", "wild");

    private Reputation() {}

    public static int points(MarketState.Account account, String sector) {
        return account.reputation.getOrDefault(sector, 0);
    }
    public static int tierOf(int points) {
        int tier = 0;
        for (int i = 1; i < THRESHOLDS.length; i++) if (points >= THRESHOLDS[i]) tier = i;
        return tier;
    }
    public static int tier(MarketState.Account account, String sector) { return tierOf(points(account, sector)); }
    public static String nameOf(int tier) { return NAMES[Math.clamp(tier, 0, NAMES.length - 1)]; }
    public static String name(MarketState.Account account, String sector) { return nameOf(tier(account, sector)); }

    /** Apply a signed delta to a sector's reputation (floor 0, cap 9999). Returns the new tier. Logs tier-ups. */
    public static int adjust(MarketState.Account account, String sector, int delta, MarketEngine engine) {
        if (account.reputation == null) account.reputation = new LinkedHashMap<>();
        int old = Math.clamp(points(account, sector), 0, CAP);
        int next = Math.clamp(old + delta, 0, CAP);
        account.reputation.put(sector, next);
        int oldTier = tierOf(old), newTier = tierOf(next);
        if (engine != null && newTier > oldTier && delta > 0) {
            engine.log(account, "Репутация в гильдии «" + MarketEngine.sectorName(sector) + "» выросла: «" + nameOf(newTier) + "».");
            engine.pushNews("Репутация: «" + nameOf(newTier) + "» в гильдии «" + MarketEngine.sectorName(sector) + "»."
                + (newTier == 1 ? " На полках появились оптовые лоты («опт»)." : ""));
        }
        return newTier;
    }

    /** Compact one-line summary, e.g. «Земледелие: Свой · Шахты: Знакомый · ...». */
    public static String summary(MarketState.Account account) {
        StringBuilder sb = new StringBuilder();
        for (String sector : SECTORS) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(MarketEngine.sectorName(sector)).append(": ").append(name(account, sector));
        }
        return sb.toString();
    }
}
