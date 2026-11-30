package ru.arena.guildmarket.economy;

import java.util.*;

/** Counters for «Аналитика» (Stage 8): one place that knows the bounds and the wiring.
 * Everything here is additive and RNG-free; the analytics never influences market behavior. */
public final class Analytics {
    private Analytics() {}
    public static final long MAX_MONEY_COUNTER = 1_000_000_000_000_000_000L;
    public static final long MAX_UNIT_COUNTER = 4_000_000_000L;
    public static final int MAX_GOOD_ENTRIES = 256;
    public static final List<String> SECTORS = List.of("farm", "mine", "build", "wild");

    /** Per-good bucket, bounded by the catalogue; created on demand. */
    static MarketState.GoodStat good(MarketState.Account a, String id) {
        var goods = a.stats.goods;
        var stat = goods.get(id);
        if (stat == null) {
            if (goods.size() >= MAX_GOOD_ENTRIES) throw new IllegalStateException("Слишком много товарных счётчиков (" + MAX_GOOD_ENTRIES + ")");
            stat = new MarketState.GoodStat();
            goods.put(id, stat);
        }
        return stat;
    }

    public static void spendOffer(MarketState.Account a, String item, int units, long cost) {
        a.stats.spentOffers = add(a.stats.spentOffers, cost, "spentOffers");
        a.stats.spentOffersCount++; a.stats.spentOffersUnits += units;
        var g = good(a, item); g.unitsBought += units; g.spent = add(g.spent, cost, "goods.spent");
    }
    public static void earnVendor(MarketState.Account a, String item, int units, long gross) {
        a.stats.earnedVendor = add(a.stats.earnedVendor, gross, "earnedVendor");
        a.stats.earnedVendorCount++; a.stats.earnedVendorUnits += units;
        var g = good(a, item); g.unitsSold += units; g.earned = add(g.earned, gross, "goods.earned");
    }
    /** Only net-of-tax reaches the player; the tax is counted separately. */
    public static void earnLot(MarketState.Account a, String item, int units, long net, long tax) {
        a.stats.earnedLots = add(a.stats.earnedLots, net, "earnedLots");
        a.stats.earnedLotsCount++; a.stats.earnedLotsUnits += units;
        a.stats.taxesPaid = add(a.stats.taxesPaid, tax, "taxesPaid");
        var g = good(a, item); g.unitsSold += units; g.earned = add(g.earned, net, "goods.earned");
    }
    public static void listLot(MarketState.Account a, long fee) {
        a.stats.listingFeesPaid = add(a.stats.listingFeesPaid, fee, "listingFeesPaid");
        a.stats.lotsListed++;
    }
    public static void earnContract(MarketState.Account a, long pay) {
        a.stats.earnedContracts = add(a.stats.earnedContracts, pay, "earnedContracts");
    }
    public static void contractCompleted(MarketState.Account a) {
        a.stats.contractsCompleted++;
    }
    public static void loanTaken(MarketState.Account a, long fee) {
        a.stats.loansTaken++;
        a.stats.bankFeesPaid = add(a.stats.bankFeesPaid, fee, "bankFeesPaid");
    }
    /** Penalty is counted once, at the overdue step; interest repaid is the interest minus the recorded penalty. */
    public static void loanOverdue(MarketState.Account a, long penalty) {
        a.stats.bankPenaltiesPaid = add(a.stats.bankPenaltiesPaid, penalty, "bankPenaltiesPaid");
    }
    public static void loanRepaid(MarketState.Account a, MarketState.Loan loan) {
        a.stats.loansRepaid++;
        long interestOnly = loan.interest - loan.penalty;
        if (interestOnly > 0) a.stats.bankInterestPaid = add(a.stats.bankInterestPaid, interestOnly, "bankInterestPaid");
    }
    public static void loanDefaulted(MarketState.Account a, long seizedValue) {
        a.stats.loansDefaulted++;
        a.stats.seizedLosses = add(a.stats.seizedLosses, seizedValue, "seizedLosses");
    }

    // ---- Guild-level lifetime flows (buyer/contract/guild funds are refilled daily; these accumulate) ----
    public static void guildVendor(MarketState state, String sector, long gross) {
        flows(state, sector).paidVendor = add(flows(state, sector).paidVendor, gross, "paidVendor");
    }
    public static void guildLot(MarketState state, long gross) {
        state.guildStats.paidLots = add(state.guildStats.paidLots, gross, "paidLots");
    }
    public static void guildContract(MarketState state, String sector, long pay) {
        flows(state, sector).paidContracts = add(flows(state, sector).paidContracts, pay, "paidContracts");
    }
    public static void guildBankFee(MarketState state, String sector, long fee) {
        if (fee > 0) flows(state, sector).bankFeesReceived = add(flows(state, sector).bankFeesReceived, fee, "bankFeesReceived");
    }
    public static void guildBankInterest(MarketState state, String sector, long interest) {
        if (interest > 0) flows(state, sector).bankInterestReceived = add(flows(state, sector).bankInterestReceived, interest, "bankInterestReceived");
    }
    public static void guildWrittenOff(MarketState state, String sector, long amount) {
        if (amount > 0) flows(state, sector).writtenOff = add(flows(state, sector).writtenOff, amount, "writtenOff");
    }
    /** Returns the live sector bucket, creating zeros for missing sectors (migration fills them eagerly too). */
    public static MarketState.SectorFlows flows(MarketState state, String sector) {
        var sectors = state.guildStats.sectors;
        var flows = sectors.get(sector);
        if (flows == null) {
            if (!SECTORS.contains(sector)) throw new IllegalArgumentException("Неизвестная гильдия: " + sector);
            flows = new MarketState.SectorFlows();
            sectors.put(sector, flows);
        }
        return flows;
    }

    /** Defensive non-null + known-sector fill; called by migration 6→7 and by validateState. */
    public static void fillMissing(MarketState state) {
        state.guildStats = state.guildStats == null ? new MarketState.GuildStats() : state.guildStats;
        if (state.guildStats.sectors == null) state.guildStats.sectors = new LinkedHashMap<>();
        for (String sector : SECTORS) state.guildStats.sectors.computeIfAbsent(sector, s -> new MarketState.SectorFlows());
        if (state.guildStats.sectors.size() > SECTORS.size()) {
            for (String key : new ArrayList<>(state.guildStats.sectors.keySet())) if (!SECTORS.contains(key)) state.guildStats.sectors.remove(key);
        }
        for (var a : state.accounts.values()) {
            a.stats = a.stats == null ? new MarketState.AccountStats() : a.stats;
            if (a.stats.goods == null) a.stats.goods = new LinkedHashMap<>();
        }
        for (var l : state.loans) if (l.penalty < 0) l.penalty = 0;
    }

    /** Reset of the whole ledger — the one and only destructive operation, always owner-confirmed client-side. */
    public static void resetAll(MarketState state, String owner) {
        var a = state.accounts.get(owner);
        if (a != null) a.stats = new MarketState.AccountStats();
        state.guildStats = new MarketState.GuildStats();
        for (String sector : SECTORS) state.guildStats.sectors.put(sector, new MarketState.SectorFlows());
    }

    private static long add(long base, long delta, String what) {
        if (delta < 0) throw new IllegalArgumentException("Отрицательная дельта: " + what);
        if (delta > MAX_MONEY_COUNTER - base) return MAX_MONEY_COUNTER; // saturate, never wrap
        return base + delta;
    }

    // ================= projection =================

    /** Top good rows by gross turnover (spent+earned), bounded and deterministic. */
    public static List<MarketView.GoodAnalytics> topGoods(MarketState.Account a, int limit) {
        return a.stats.goods.entrySet().stream()
            .sorted(Comparator.comparingLong((Map.Entry<String, MarketState.GoodStat> e) -> turnover(e.getValue()))
                .thenComparing(Map.Entry::getKey))
            .limit(limit)
            .map(e -> new MarketView.GoodAnalytics(e.getKey(), e.getValue().unitsBought, e.getValue().unitsSold, e.getValue().spent, e.getValue().earned))
            .toList();
    }
    private static long turnover(MarketState.GoodStat g) {
        long sum = g.spent + g.earned; // each bounded to < 1e18; sum < 2e18, no wrap
        return sum;
    }

    public static MarketView.Analytics project(MarketState state, String owner) {
        var a = state.accounts.get(owner);
        MarketState.AccountStats s = a == null ? new MarketState.AccountStats() : a.stats;
        long goodsTurnover = 0;
        for (var g : s.goods.values()) goodsTurnover = add(goodsTurnover, turnover(g), "goodsTurnover");
        long net = s.earnedVendor + s.earnedLots + s.earnedContracts
            - s.spentOffers - s.listingFeesPaid - s.taxesPaid
            - s.bankInterestPaid - s.bankFeesPaid - s.bankPenaltiesPaid;
        var totals = new MarketView.AnalyticsTotals(s.spentOffers, s.spentOffersCount, s.spentOffersUnits,
            s.earnedVendor, s.earnedVendorCount, s.earnedVendorUnits,
            s.earnedLots, s.earnedLotsCount, s.earnedLotsUnits,
            s.taxesPaid, s.listingFeesPaid, s.lotsListed,
            s.earnedContracts, s.contractsCompleted,
            s.loansTaken, s.loansRepaid, s.loansDefaulted,
            s.bankInterestPaid, s.bankFeesPaid, s.bankPenaltiesPaid, s.seizedLosses,
            net);
        List<MarketView.GoodAnalytics> top = a == null ? List.of() : topGoods(a, 5);
        List<MarketView.GuildSectorFlows> guild = new ArrayList<>();
        for (String sector : SECTORS) {
            var f = state.guildStats.sectors.get(sector);
            if (f != null) guild.add(new MarketView.GuildSectorFlows(sector, f.paidVendor, f.paidContracts, f.bankFeesReceived, f.bankInterestReceived, f.writtenOff));
        }
        return new MarketView.Analytics(totals, top, guild, state.guildStats.paidLots, goodsTurnover);
    }
}
