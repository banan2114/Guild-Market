package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

/** Secondary task window, not a fifth primary tab. Loans are funded from guild sector budgets, never printed; one active loan per account. */
final class BankScreen extends MarketChildScreen {
    private static final int[] TERMS = {48, 96, 168};
    private static final int[] RATE_PCT = {4, 8, 14};
    private int amountIndex, termIndex;
    private final List<ButtonWidget> amountButtons = new ArrayList<>(), termButtons = new ArrayList<>();

    BankScreen(MarketScreen parent) { super(parent, "Банк гильдии"); }

    private MarketView.LoanRow loan() { return parent.data().loans().isEmpty() ? null : parent.data().loans().getFirst(); }
    private List<Long> amounts() {
        long max = parent.data().bankMaxLoan(), min = parent.data().bankMinLoan();
        long[] candidates = {min, 1_000_000L, max};
        List<Long> out = new ArrayList<>();
        for (long c : candidates) { long v = Math.clamp(c, min, max); if (out.isEmpty() || out.getLast() != v) out.add(v); }
        return out;
    }
    private long principal() { var a = amounts(); return a.get(Math.clamp(amountIndex, 0, a.size() - 1)); }
    // Server applies the same rule at issuance (Bank.interestFor/feeFor): −1 п.п. per rank (cap 2), fee waived at «Уважаемый».
    private long interest() { return TradeMath.roundedCharge(principal(), Math.max(0, RATE_PCT[termIndex] - parent.data().bankRebatePp()) / 100.0); }
    private long fee() { return parent.data().bankFeeWaived() ? 0 : TradeMath.roundedCharge(principal(), .01); }

    @Override protected void init() {
        bounds(420, 300); clearChildren(); amountButtons.clear(); termButtons.clear();
        if (!parent.data().bankEnabled()) { button(x + w - 100, y + h - 29, 90, "Назад", false, this::close); return; }
        var active = loan();
        if (active == null) {
            for (int i = 0; i < amounts().size(); i++) {
                int index = i;
                amountButtons.add(button(x + 10 + i * 128, y + 58, 118, MarketScreen.money(amounts().get(i)), amountIndex == i, () -> { amountIndex = index; init(); }));
            }
            for (int i = 0; i < TERMS.length; i++) {
                int index = i;
                termButtons.add(button(x + 10 + i * 128, y + 88, 118, TERMS[i] + " ч · " + RATE_PCT[i] + "%", termIndex == i, () -> { termIndex = index; init(); }));
            }
            button(x + 10, y + h - 58, w - 20, "Взять кредит: " + MarketScreen.money(principal()), true, this::take);
        } else {
            button(x + 10, y + h - 58, w - 20, "Вернуть досрочно: " + MarketScreen.money(active.principal() + active.interest()), true, this::repay);
        }
        button(x + 10, y + h - 29, 90, "Назад", false, this::close);
    }

    private String reason() {
        if (parent.busy()) return "Ожидается ответ или торговля заблокирована";
        if (principal() > parent.data().bankMaxLoan()) return "Сумма больше лимита банка";
        if (parent.data().cash() < fee()) return "Недостаточно денег на комиссию " + MarketScreen.money(fee());
        return "";
    }
    private void take() {
        if (!reason().isEmpty()) return;
        long p = principal(), interest = interest(), fee = fee();
        client.setScreen(new ConfirmTradeScreen(parent, new MarketScreen.Trade("loan_take", "", 0, p, TERMS[termIndex], parent.data().revision(), "Взять кредит?",
            List.of("Сумма: " + MarketScreen.money(p) + " · срок " + TERMS[termIndex] + " ч",
                "Проценты (фиксировано): " + MarketScreen.money(interest) + (parent.data().bankRebatePp() > 0 ? " (скидка репутации −" + parent.data().bankRebatePp() + " п.п.)" : "") + " · комиссия " + (fee() == 0 ? "снята за репутацию" : MarketScreen.money(fee())),
                "Вернуть до Ч" + (parent.data().hour() + TERMS[termIndex]) + " ровно " + MarketScreen.money(p + interest),
                "Комиссия спишется сразу. Невозврат: гильдия изымет товар из почты.")), this));
    }
    private void repay() {
        var active = loan(); if (active == null || parent.busy()) return;
        client.setScreen(new ConfirmTradeScreen(parent, new MarketScreen.Trade("loan_repay", "", 0, 0, 0, parent.data().revision(), "Вернуть кредит?",
            List.of("Кредит #" + active.id() + ": основной долг " + MarketScreen.money(active.principal()),
                "Проценты: " + MarketScreen.money(active.interest()),
                "К списанию сейчас: " + MarketScreen.money(active.principal() + active.interest()))), this));
    }

    @Override public void tick() { super.tick(); if (loan() != null && amountButtons.size() > 0) init(); }
    @Override public void render(DrawContext c, int mx, int my, float delta) {
        panel(c);
        String status = parent.statusMessage();
        if (!parent.data().bankEnabled()) {
            text(c, "Банк закрыт", x + w - 105, y + 12, GOLD, 100);
            wrapped(c, "Банк гильдии отключён в настройках (bankEnabled). Включите bankEnabled снова в конфиге, чтобы выдавать кредиты.", x + 12, y + 44, w - 24, MUTED);
            text(c, status, x + 10, y + h - 43, MUTED, w - 20); super.render(c, mx, my, delta); return;
        }
        var active = loan();
        if (active != null) {
            text(c, "Активный кредит", x + w - 128, y + 12, GOLD, 125);
            text(c, "Кредит #" + active.id() + " · из средств «" + MarketEngine.sectorName(active.sector()) + "»", x + 12, y + 38, WHITE, w - 24);
            text(c, "Основной долг: " + MarketScreen.money(active.principal()), x + 12, y + 54, WHITE, w - 24);
            text(c, "Проценты (фикс): " + MarketScreen.money(active.interest()) + " · комиссия " + MarketScreen.money(active.fee()) + " уплачена", x + 12, y + 68, MUTED, w - 24);
            text(c, "К возврату: " + MarketScreen.money(active.principal() + active.interest()) + " до Ч" + active.due(), x + 12, y + 86, GOLD, w - 24);
            text(c, "До срока: ~" + HistoryUi.duration(Math.max(0, active.due() - parent.data().hour()), parent.data().ticksPerHour()), x + 12, y + 102, MUTED, w - 24);
            String state = active.status().equals("overdue")
                ? "Просрочен: пеня +5% уже добавлена. После отсрочки гильдия изымет товар из почты на сумму долга."
                : "Один активный кредит на счёт. Досрочное погашение — без штрафа.";
            wrapped(c, state, x + 12, y + 122, w - 24, active.status().equals("overdue") ? RED : MUTED);
            text(c, status, x + 10, y + h - 77, MUTED, w - 20);
        } else {
            text(c, "Выдача кредитов", x + w - 135, y + 12, GOLD, 130);
            wrapped(c, "Гильдия выдаёт кредиты из своего бюджета. Деньги не печатаются: заём уменьшает скупку на сегодня, возврат пополняет бюджет снова.", x + 12, y + 36, w - 24, MUTED);
            text(c, "Сумма:", x + 12, y + 46, MUTED, w - 24);
            text(c, "Срок и ставка:", x + 12, y + 78, MUTED, w - 24);
            text(c, "Итого: " + MarketScreen.money(principal()) + " + " + MarketScreen.money(interest()) + " процентов · комиссия " + MarketScreen.money(fee()), x + 12, y + 116, WHITE, w - 24);
            text(c, "Вернуть: " + MarketScreen.money(principal() + interest()) + " до Ч" + (parent.data().hour() + TERMS[termIndex]), x + 12, y + 132, GOLD, w - 24);
            text(c, "Один активный кредит. При невозврате гильдия изымает товар из почты; остаток долга списывается.", x + 12, y + 150, MUTED, w - 24);
            text(c, "Репутация гильдий: −1% к процентам за ранг (до −2 п.п.), комиссия снята на «Уважаемый»+.", x + 12, y + 166, MUTED, w - 24);
            String reason = reason(); if (!reason.isEmpty()) text(c, reason, x + 12, y + 180, RED, w - 24);
        }
        text(c, status.isEmpty() ? "Гильдия пополняет бюджет каждые 24 часа" : status, x + 10, y + h - 43, MUTED, w - 20);
        super.render(c, mx, my, delta);
    }
}
