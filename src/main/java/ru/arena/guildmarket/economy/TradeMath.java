package ru.arena.guildmarket.economy;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Exact, shared client/server calculations. No floating point cent rounding. */
public final class TradeMath {
    private TradeMath() {}
    public static long roundedCharge(long gross, double rate) {
        if (gross < 0 || !Double.isFinite(rate) || rate < 0 || rate > 1)
            throw new IllegalArgumentException("Некорректная сумма/ставка");
        return BigDecimal.valueOf(gross).multiply(BigDecimal.valueOf(rate)).setScale(0, RoundingMode.CEILING).longValueExact();
    }
    public static long listingFee(long gross, double rate) { return Math.max(1, roundedCharge(gross, rate)); }
    public static long total(long unitPrice, int count) {
        if (unitPrice < 1 || count < 1 || count > 64) throw new IllegalArgumentException("Проверьте цену и количество (1–64)");
        return Math.multiplyExact(unitPrice, count);
    }
    public static long parsePrice(String text) {
        if (text == null || !text.matches("[0-9]{1,9}([.,][0-9]{1,2})?")) return 0;
        try { return new BigDecimal(text.replace(',', '.')).movePointRight(2).longValueExact(); }
        catch (ArithmeticException ex) { return 0; }
    }
    public static int purchaseMaximum(long cash,long unitPrice,int available) {
        if(cash<0||unitPrice<1||available<1)return 0;
        return (int)Math.min(64,Math.min(available,cash/unitPrice));
    }
    public static int parseCount(String text) {
        try { int n = Integer.parseInt(text); return n >= 1 && n <= 64 ? n : 0; }
        catch (NumberFormatException ex) { return 0; }
    }
}
