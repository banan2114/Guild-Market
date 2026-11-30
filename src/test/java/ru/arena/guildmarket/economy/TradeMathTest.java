package ru.arena.guildmarket.economy;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TradeMathTest {
    @Test void exactPercentageDoesNotAcquireFloatingPointExtraCent(){
        assertEquals(7,TradeMath.roundedCharge(100,.07));assertEquals(14,TradeMath.roundedCharge(200,.07));
        assertEquals(29,TradeMath.roundedCharge(100,.29));
    }
    @Test void fractionalChargesRoundUpAndListingHasMinimum(){
        assertEquals(1,TradeMath.listingFee(1,.02));assertEquals(39,TradeMath.listingFee(1920,.02));
        assertEquals(1,TradeMath.listingFee(500,0));assertEquals(0,TradeMath.roundedCharge(500,0));
    }
    @Test void parseUsesCreditsAndAcceptsDecimalComma(){
        assertEquals(1250,TradeMath.parsePrice("12.50"));assertEquals(1250,TradeMath.parsePrice("12,50"));
        assertEquals(1,TradeMath.parsePrice("0.01"));assertEquals(1200,TradeMath.parsePrice("12"));
    }
    @Test void invalidPriceCannotBecomeUnexpectedNumber(){
        for(String s:new String[]{"","-1","1e4","NaN","Infinity","1.234","2."," 2","1,2.3","999999999999999999999999"})assertEquals(0,TradeMath.parsePrice(s),s);
    }
    @Test void countIsBoundedAndWhole(){
        assertEquals(64,TradeMath.parseCount("64"));assertEquals(1,TradeMath.parseCount("1"));
        for(String s:new String[]{"","0","-1","65","1.2","9999999999999"})assertEquals(0,TradeMath.parseCount(s));
    }
    @Test void invalidRatesAndOverflowFailBeforeMoneyChanges(){
        assertThrows(IllegalArgumentException.class,()->TradeMath.roundedCharge(1,Double.NaN));
        assertThrows(IllegalArgumentException.class,()->TradeMath.roundedCharge(-1,.02));
        assertThrows(IllegalArgumentException.class,()->TradeMath.total(1,65));
        assertThrows(ArithmeticException.class,()->TradeMath.total(Long.MAX_VALUE,64));
    }
    @Test void partialSaleTaxIsNeverUnderstatedAsGuaranteedExactNet(){
        assertEquals(1,TradeMath.roundedCharge(2,.05));assertEquals(2,TradeMath.roundedCharge(1,.05)*2);
    }
}
