package ru.arena.guildmarket.economy;

import java.util.*;
import static ru.arena.guildmarket.economy.MarketState.Loan;

/** Created per call by {@link MarketEngine#bank()}; cheap and stateless apart from the engine reference. */

/** Stage 6 · Guild Bank: loans funded from (and repaid into) guild sector funds.
 *
 * <p>No new currency is ever printed: at issuance the principal moves from the sector with the
 * deepest budget to the borrower; at repayment principal+interest move back. Interest is a flat
 * fee fixed at issuance and never compounds — the player can always tell exactly what the loan costs.
 *
 * <p>One active loan per account. Reputation for repayment is granted only after {@value #REPUTATION_MIN_HOURS} market hours outstanding (anti take/repay farming). The borrower picks any term from 24 to 336 h in 24 h steps; interest is flat,
 * 2 % per 24 h block (24 h → 2 %, 168 h → 14 %, 336 h → 28 %), plus a 1 %
 * issuance fee (paid up front, credited to the same sector). If the borrower cannot pay at the
 * due hour, the loan becomes {@code overdue}: a 24 h grace starts and a one-off 5 % penalty is added
 * to the interest. Still unpaid after the grace, the loan {@code default}s: the guild seizes goods
 * from the borrower's market mailbox at current vendor prices (never more than owed — fractional
 * debt is forgiven), and the remainder is written off as the guild's loss. No permanent bans: the
 * cost of defaulting is the goods taken and the terms wasted, nothing more.
 *
 * <p>Loans consume no RNG; the daily guild-funds reset is unchanged (the guild is free to lend
 * today what it will anyway re-fill tomorrow). Deterministic and fully replayable.
 */
public final class Bank {
    public static final long MIN_TERM_HOURS = 24;
    public static final long MAX_TERM_HOURS = 336;
    public static final long TERM_STEP_HOURS = 24;
    public static final long RATE_PERIOD_HOURS = 24;
    /** Flat interest percent per {@value #RATE_PERIOD_HOURS} h block; term 24–336 h ⇒ 2–28 %. */
    public static final long RATE_PCT_PER_PERIOD = 2;
    public static final double FEE_RATE = 0.01;
    public static final double OVERDUE_PENALTY_RATE = 0.05;
    public static final int GRACE_HOURS = 24;
    /** Keep at most one settled loan in history per account for the projection; the rest are pruned. */
    public static final int HISTORY_PER_OWNER = 1;
    /** Reputation is awarded only once the loan has been outstanding this many market hours —
     * same-minute take/repay loops must not farm reputation for free. */
    public static final long REPUTATION_MIN_HOURS = 6;

    private final MarketEngine e;
    Bank(MarketEngine engine) { e = engine; }

    /** Validate persisted loans; ids join the shared order/offer id space. */
    public void validate(Set<Long> ids) {
        if (e.state.loans == null || e.state.loans.size() > 256) throw new IllegalArgumentException("Слишком много кредитов");
        Set<String> seenLive = new HashSet<>();
        for (Loan l : e.state.loans) {
            if (l == null) throw new IllegalArgumentException("Повреждённый кредит");
            if (l.id < 1 || l.id >= e.state.nextId || !ids.add(l.id)) throw new IllegalArgumentException("Повреждённый кредит: id");
            if (l.owner == null || l.owner.isBlank() || l.owner.length() > 64 || !e.state.accounts.containsKey(l.owner))
                throw new IllegalArgumentException("Повреждённый кредит: владелец");
            if (l.principal < 1 || l.principal > MarketEngine.MAX_CASH || l.interest < 0 || l.fee < 0)
                throw new IllegalArgumentException("Повреждённый кредит: суммы");
            if (l.takenAt < 0 || l.due < l.takenAt)
                throw new IllegalArgumentException("Повреждённый кредит: сроки");
            if (List.of("open", "overdue", "repaid", "defaulted").contains(l.status) == false)
                throw new IllegalArgumentException("Повреждённый кредит: статус " + l.status);
            boolean live = l.status.equals("open") || l.status.equals("overdue");
            if (live && !seenLive.add(l.owner)) throw new IllegalArgumentException("Два живых кредита у «" + l.owner + "»");
            if (!List.of("farm", "mine", "build", "wild").contains(l.sector))
                throw new IllegalArgumentException("Повреждённый кредит: сектор " + l.sector);
        }
    }

    /** Sector the guild would lend from right now: the deepest budget, ties to the earliest guild. */
    public String preferredSector() {
        String[] sectors = MarketEngine.sectorIds();
        String sector = sectors[0]; long best = -1;
        for (String s : sectors) {
            long funds = e.state.guildFunds.get(s);
            if (funds > best) { best = funds; sector = s; }
        }
        return sector;
    }
    /** Interest rebate, in percentage points, a borrower from {@code owner} would get right now (same rule as {@link #take}). */
    public long previewRebatePp(String owner) {
        var a=e.account(owner);
        return rebateFor(Reputation.tier(a, preferredSector()) + Deeds.bankBonus(a));
    }
    /** Whether the issuance fee would be waived for {@code owner} right now («Уважаемый» in the funding guild). */
    public boolean previewFeeWaived(String owner) {
        var a=e.account(owner);
        return Reputation.tier(a, preferredSector()) + Deeds.bankBonus(a) >= Reputation.FEE_WAIVED_TIER;
    }
    /** Interest percent for a term; only multiples of 24 h inside [24, 336] are legal. */
    public static long ratePctFor(long termHours) {
        if (termHours < MIN_TERM_HOURS || termHours > MAX_TERM_HOURS || termHours % TERM_STEP_HOURS != 0)
            throw MarketEngine.failFor("Недоступный срок: от 24 до 336 часов, шаг 24 ч");
        return termHours / RATE_PERIOD_HOURS * RATE_PCT_PER_PERIOD;
    }
    /** Flat interest for (principal, term). */
    public long interestFor(long principal, long termHours) {
        return TradeMath.roundedCharge(principal, ratePctFor(termHours) / 100.0);
    }
    /** Interest rebate (in percentage points) for a borrower of the given sector's rank. */
    public long rebateFor(int tier) { return Math.clamp(tier, 0, Reputation.MAX_RATE_REBATE); }
    public long interestFor(long principal, long termHours, int tier) {
        return TradeMath.roundedCharge(principal, Math.max(0, ratePctFor(termHours) - rebateFor(tier)) / 100.0);
    }
    public long feeFor(long principal, int tier) {
        return tier >= Reputation.FEE_WAIVED_TIER ? 0 : TradeMath.roundedCharge(principal, FEE_RATE);
    }
    /** Backwards-compatible flat fee (rank 0). */
    public long feeFor(long principal) { return feeFor(principal, 0); }
    /** The borrower's active (open or overdue) loan, if any. */
    public Optional<Loan> activeLoan(String owner) {
        return e.state.loans.stream().filter(l -> l.owner.equals(owner) && (l.status.equals("open") || l.status.equals("overdue"))).findFirst();
    }
    public long owedNow(Loan loan) { return loan.principal + loan.interest; }

    public long take(String owner, long principal, long termHours) {
        if (!e.config.bankEnabled) throw MarketEngine.failFor("Банк гильдии закрыт в настройках");
        long p = principal;
        if (p < e.config.bankMinLoan || p > e.config.bankMaxLoan)
            throw MarketEngine.failFor("Кредит: от " + MarketEngine.money(e.config.bankMinLoan) + " до " + MarketEngine.money(e.config.bankMaxLoan));
        if (activeLoan(owner).isPresent()) throw MarketEngine.failFor("У вас уже есть активный кредит");
        var a = e.account(owner);
        // Fund from the deepest sector: the guild lends what it will anyway re-fill daily.
        String sector = preferredSector();
        long best = e.state.guildFunds.get(sector);
        if (best < p) throw MarketEngine.failFor("Гильдия исчерпала выдаваемые средства на сегодня (" + MarketEngine.money(best) + " доступно)");
        int tier = Reputation.tier(a, sector) + Deeds.bankBonus(a);
        long interest = interestFor(p, termHours, tier);
        long fee = feeFor(p, tier);
        if (a.cash < fee) throw MarketEngine.failFor("Недостаточно денег на комиссию " + MarketEngine.money(fee));
        a.cash -= fee;
        e.state.guildFunds.put(sector, best - p + fee);
        Analytics.loanTaken(a, fee);
        Analytics.guildBankFee(e.state, sector, fee);
        credit(a, p);
        Loan loan = new Loan();
        loan.id = e.state.nextId++; loan.owner = owner; loan.principal = p; loan.interest = interest; loan.fee = fee;
        loan.takenAt = e.state.hour; loan.due = e.state.hour + termHours; loan.sector = sector; loan.status = "open";
        e.state.loans.add(loan);
        pruneSettled();
        long rebate = rebateFor(tier);
        e.log(a, "Кредит #" + loan.id + ": " + MarketEngine.money(p) + " из средств «" + MarketEngine.sectorName(sector) + "» на " + termHours + " ч; проценты " + MarketEngine.money(interest) + (rebate > 0 ? " (скидка репутации −" + rebate + " п.п.)" : "") + (fee > 0 ? ", комиссия " + MarketEngine.money(fee) : ", комиссия снята за репутацию «Уважаемый+»") + ". Вернуть до Ч" + loan.due + ": " + MarketEngine.money(owedNow(loan)));
        return loan.id;
    }

    /** Early repayment in full; after the due hour it happens automatically. */
    public void repay(String owner) {
        Loan loan = activeLoan(owner).orElseThrow(() -> MarketEngine.failFor("Активного кредита нет"));
        var a = e.account(owner);
        long total = owedNow(loan);
        if (a.cash < total) throw MarketEngine.failFor("Для досрочного возвращения нужно " + MarketEngine.money(total) + "; будет списано автоматически при наступлении срока");
        a.cash -= total;
        e.state.guildFunds.put(loan.sector, e.state.guildFunds.getOrDefault(loan.sector, 0L) + total);
        loan.status = "repaid";
        Analytics.loanRepaid(a, loan);
        Analytics.guildBankInterest(e.state, loan.sector, loan.interest);
        long outstanding = e.state.hour - loan.takenAt;
        boolean earned = outstanding >= REPUTATION_MIN_HOURS;
        e.log(a, "Кредит #" + loan.id + " возвращён досрочно: " + MarketEngine.money(total) + " (основной долг " + MarketEngine.money(loan.principal) + " + проценты " + MarketEngine.money(loan.interest) + ")"
            + (earned ? "" : ". Очки репутации не начислены: кредит должен пробыть в обороте не менее " + REPUTATION_MIN_HOURS + " ч"));
        if (earned) Reputation.adjust(a, loan.sector, +5, e);
    }

    /** Once per market hour (before contracts): collect dues, flag overdue, default at the end of grace. */
    public void advance() {
        if (e.state.loans.isEmpty()) return;
        for (Loan loan : e.state.loans) {
            if (loan.status.equals("repaid") || loan.status.equals("defaulted")) continue;
            if (e.state.hour < loan.due) continue;
            var a = e.state.accounts.get(loan.owner);
            if (a == null) continue;
            long total = owedNow(loan);
            if (a.cash >= total) {
                a.cash -= total;
                e.state.guildFunds.put(loan.sector, e.state.guildFunds.getOrDefault(loan.sector, 0L) + total);
                loan.status = "repaid";
                Analytics.loanRepaid(a, loan);
                Analytics.guildBankInterest(e.state, loan.sector, loan.interest);
                e.log(a, "Кредит #" + loan.id + " возвращён: " + MarketEngine.money(total) + " списано автоматически");
                if (e.state.hour - loan.takenAt >= REPUTATION_MIN_HOURS) Reputation.adjust(a, loan.sector, +5, e);
                continue;
            }
            if (loan.status.equals("open")) {
                long penalty = TradeMath.roundedCharge(loan.principal, OVERDUE_PENALTY_RATE);
                loan.interest += penalty;
                loan.penalty = penalty;
                loan.status = "overdue";
                Analytics.loanOverdue(a, penalty);
                loan.due = e.state.hour + GRACE_HOURS;
                e.log(a, "Срок кредита #" + loan.id + " вышел: не хватает до " + MarketEngine.money(total) + ". Отсрочка до Ч" + loan.due + ", пеня " + MarketEngine.money(penalty) + " уже добавлена. После отсрочки гильдия изымет товар из почты.");
                Reputation.adjust(a, loan.sector, -2, e);
                continue;
            }
            // Already overdue, grace expired: seize the mailbox at vendor prices, never more than owed.
            long seizedValue = seize(a, loan);
            long remainder = Math.max(0, owedNow(loan) - seizedValue);
            e.state.guildFunds.put(loan.sector, e.state.guildFunds.getOrDefault(loan.sector, 0L) + seizedValue);
            Analytics.loanDefaulted(a, seizedValue);
            Analytics.guildWrittenOff(e.state, loan.sector, remainder);
            loan.status = "defaulted";
            e.log(a, "Кредит #" + loan.id + " не возвращён: гильдия изъяла товар из почты на " + MarketEngine.money(seizedValue)
                + (remainder > 0 ? "; остаток долга " + MarketEngine.money(remainder) + " гильдия списывает как убыток" : "") + ". Новый кредит можно взять снова.");
            Reputation.adjust(a, loan.sector, -10, e);
        }
        pruneSettled();
    }

    /** Remove goods from the mailbox, cheapest-to-cover debt first is NOT defined; instead iterate the catalogue in order and take whole units. */
    private long seize(MarketState.Account a, Loan loan) {
        long remaining = owedNow(loan);
        long seized = 0;
        for (var g : e.config.goods) {
            if (remaining <= 0) break;
            int have = a.mailbox.getOrDefault(g.id(), 0);
            if (have < 1) continue;
            long price = Math.max(1, e.vendorPrice(g.id()));
            long units = Math.min(have, remaining / price);
            if (units < 1) continue; // never seize a unit that is worth more than the debt remaining
            long value = units * price;
            int left = have - (int) units;
            if (left == 0) a.mailbox.remove(g.id()); else a.mailbox.put(g.id(), left);
            seized += value; remaining -= value;
        }
        return seized;
    }

    /** Bounded history: keep the active loans and at most HISTORY_PER_OWNER settled loans per owner. */
    private void pruneSettled() {
        Map<String, Integer> kept = new HashMap<>();
        List<Loan> out = new ArrayList<>(e.state.loans.size());
        for (int i = e.state.loans.size() - 1; i >= 0; i--) {
            Loan l = e.state.loans.get(i);
            if (l.status.equals("repaid") || l.status.equals("defaulted")) {
                int k = kept.merge(l.owner, 1, Integer::sum);
                if (k > HISTORY_PER_OWNER) continue;
            }
            out.add(l);
        }
        Collections.reverse(out);
        e.state.loans = out;
    }

    private void credit(MarketState.Account a, long n) {
        if (n < 0 || a.cash > MarketEngine.MAX_CASH - n) throw MarketEngine.failFor("Лимит кошелька");
        a.cash += n;
    }
}
