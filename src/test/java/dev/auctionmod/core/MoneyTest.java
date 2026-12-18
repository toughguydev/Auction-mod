package dev.auctionmod.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MoneyTest {
    @Test
    void parsesSuffixes() {
        assertEquals(5_000_000L, Money.parse("5M").getAsLong());
        assertEquals(5_000_000L, Money.parse("5.0M").getAsLong());
        assertEquals(5_200_000L, Money.parse("$5.2m").getAsLong());
        assertEquals(50_000L, Money.parse("50k").getAsLong());
        assertEquals(1_200_000_000L, Money.parse("1.2B").getAsLong());
        assertEquals(8_100_000L, Money.parse("8.1M").getAsLong());
    }

    @Test
    void parsesSeparators() {
        assertEquals(1_500_000L, Money.parse("1,500,000").getAsLong());
        assertEquals(1_500L, Money.parse("1,500").getAsLong());
        assertEquals(5_500_000L, Money.parse("5,5M").getAsLong());
        assertEquals(123L, Money.parse("123").getAsLong());
    }

    @Test
    void rejectsGarbage() {
        assertTrue(Money.parse("").isEmpty());
        assertTrue(Money.parse("abc").isEmpty());
        assertTrue(Money.parse("M").isEmpty());
        assertTrue(Money.parse("5..5M").isEmpty());
        assertTrue(Money.parse(null).isEmpty());
    }

    @Test
    void formats() {
        assertEquals("950", Money.format(950));
        assertEquals("50K", Money.format(50_000));
        assertEquals("12.5K", Money.format(12_500));
        assertEquals("5M", Money.format(5_000_000));
        assertEquals("5.25M", Money.format(5_250_000));
        assertEquals("1.2B", Money.format(1_200_000_000L));
        assertEquals("-$3.1M", Money.dollars(-3_100_000));
        assertEquals("$999.9K", Money.dollars(999_999));
    }
}
