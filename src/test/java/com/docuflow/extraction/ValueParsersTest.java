package com.docuflow.extraction;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ValueParsersTest {

    private static BigDecimal amount(String s) {
        return ValueParsers.parseAmount(s).orElseThrow().value();
    }

    @Test
    void parsesInternationalNumberFormats() {
        assertEquals(new BigDecimal("12500.00"), amount("R 12,500.00"));
        assertEquals(new BigDecimal("12500.00"), amount("12.500,00 EUR"));
        assertEquals(new BigDecimal("12500.00"), amount("R 12 500,00"));
        assertEquals(new BigDecimal("1234.50"), amount("CHF 1'234.50"));
        assertEquals(new BigDecimal("-45.00"), amount("(45.00)"));
        assertEquals(new BigDecimal("99.9"), amount("$99.9"));
        assertEquals(new BigDecimal("12500"), amount("12,500"));
    }

    @Test
    void amountSkipsPercentagesAndTakesTheLastNumber() {
        assertEquals(new BigDecimal("1630.43"), amount("(15%): R 1,630.43"));
        assertTrue(ValueParsers.parseAmount("15%").isEmpty());
    }

    @Test
    void parsesDatesInCommonLayouts() {
        assertEquals("2026-12-01", ValueParsers.parseDate("2026-12-01").orElseThrow().value());
        assertEquals("2026-12-31", ValueParsers.parseDate("Due: 31 December 2026").orElseThrow().value());
        assertEquals("2026-12-31", ValueParsers.parseDate("Dec 31, 2026").orElseThrow().value());
        assertEquals("2026-03-07", ValueParsers.parseDate("7th Mar 2026").orElseThrow().value());
        assertEquals("2026-12-01", ValueParsers.parseDate("01/12/2026").orElseThrow().value()); // day-first default
        assertEquals("2026-12-31", ValueParsers.parseDate("12/31/2026").orElseThrow().value()); // only valid month-first
        assertEquals("2026-04-05", ValueParsers.parseDate("05.04.26").orElseThrow().value());
        assertTrue(ValueParsers.parseDate("31/02/2026").isEmpty());
        assertTrue(ValueParsers.parseDate("INV-2026-001").isEmpty());
    }

    @Test
    void ambiguousDatesCarryLowerCertainty() {
        assertTrue(ValueParsers.parseDate("01/12/2026").orElseThrow().certainty() < 1.0);
        assertEquals(1.0, ValueParsers.parseDate("2026-12-01").orElseThrow().certainty());
    }

    @Test
    void detectsCurrencies() {
        assertEquals("ZAR", ValueParsers.parseCurrency("Currency: ZAR").orElseThrow().value());
        assertEquals("ZAR", ValueParsers.parseCurrency("Total R 1,200.00").orElseThrow().value());
        assertEquals("EUR", ValueParsers.parseCurrency("€ 99").orElseThrow().value());
        assertTrue(ValueParsers.parseCurrency("ALL TOP ITEMS").isEmpty());
    }

    @Test
    void numberTokensRejectMixedAlphanumerics() {
        assertTrue(ValueParsers.findNumbers("HP 305A").isEmpty());
        assertEquals(1, ValueParsers.findNumbers("Qty 4").size());
    }
}
