package dev.auctionmod.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DurationsTest {
    @Test
    void parsesInputs() {
        assertEquals(60_000, Durations.parse("60"));
        assertEquals(60_000, Durations.parse("60s"));
        assertEquals(300_000, Durations.parse("5m"));
        assertEquals(90_000, Durations.parse("1m30s"));
        assertEquals(3_600_000, Durations.parse("1H"));
        assertEquals(90_000, Durations.parse(" 1m 30s "));
    }

    @Test
    void rejectsGarbage() {
        assertEquals(0, Durations.parse(""));
        assertEquals(0, Durations.parse("abc"));
        assertEquals(0, Durations.parse("5x"));
        assertEquals(0, Durations.parse("m5"));
        assertEquals(0, Durations.parse(null));
    }

    @Test
    void formats() {
        assertEquals("0:09", Durations.format(8_200));
        assertEquals("1:05", Durations.format(65_000));
        assertEquals("1:02:30", Durations.format(3_750_000));
        assertEquals("0:00", Durations.format(0));
        assertEquals("∞", Durations.format(Long.MAX_VALUE));
    }
}
