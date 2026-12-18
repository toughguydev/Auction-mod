package dev.auctionmod.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AuctionTest {
    private static final long M = 1_000_000L;

    private static Payment pay(String who, long amount, long time) {
        return new Payment(who, amount, time, "");
    }

    @Test
    void highestTotalWinsAndNobodyGetsMoneyBack() {
        Auction a = Auction.bid(1, "minecraft:gilded_blackstone", "Gilded Blackstone", 1, 0, 60_000, 0);
        assertEquals(Auction.Outcome.NEW_LEADER, a.apply(pay("Mathios7", 5 * M, 1_000), 1_000).outcome());
        assertEquals(Auction.Outcome.NEW_LEADER, a.apply(pay("Bob", 6 * M, 2_000), 2_000).outcome());
        // Zahlungen addieren sich: Mathios7 hat jetzt 7M
        assertEquals(Auction.Outcome.NEW_LEADER, a.apply(pay("mathios7", 2 * M, 3_000), 3_000).outcome());
        assertEquals(7 * M, a.totalFor("Mathios7"));

        assertTrue(a.tick(60_000));
        assertEquals(Auction.State.ENDED, a.state);
        assertEquals("Mathios7", a.winner);
        assertEquals(7 * M, a.winningTotal);
        assertEquals(13 * M, a.totalReceived());
    }

    @Test
    void profitAgainstItemValue() {
        // Screenshot: für 8.1M gekauft, für 5M versteigert -> -3.1M
        Auction a = Auction.bid(1, "minecraft:gilded_blackstone", "Gilded Blackstone", 1, 0, 60_000, 0);
        a.itemValue = 8_100_000L;
        a.apply(pay("Mathios7", 5 * M, 1_000), 1_000);
        a.tick(60_000);
        assertEquals(-3_100_000L, a.profit());
    }

    @Test
    void tieGoesToWhoReachedFirst() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 60_000, 0);
        a.apply(pay("A", 5 * M, 1_000), 1_000);
        assertEquals(Auction.Outcome.BID, a.apply(pay("B", 5 * M, 2_000), 2_000).outcome());
        assertEquals("A", a.leader().player());
    }

    @Test
    void belowMinimumCountsAsDonation() {
        Auction a = Auction.bid(1, "x", "X", 1, 3 * M, 60_000, 0);
        assertEquals(Auction.Outcome.DONATION, a.apply(pay("Kid", 100_000, 1_000), 1_000).outcome());
        assertNull(a.leader());
        assertEquals(100_000, a.donations());
        // Wer später nachlegt und das Minimum erreicht, bietet mit der ganzen Summe
        assertEquals(Auction.Outcome.NEW_LEADER, a.apply(pay("Kid", 3 * M, 2_000), 2_000).outcome());
        assertEquals(3_100_000, a.topBid());
        assertEquals(0, a.donations());
    }

    @Test
    void noBidsEndsWithoutWinner() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 10_000, 0);
        assertFalse(a.tick(9_999));
        assertTrue(a.tick(10_000));
        assertNull(a.winner);
    }

    @Test
    void paymentsAfterEndAreIgnored() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 10_000, 0);
        assertEquals(Auction.Outcome.IGNORED, a.apply(pay("Late", M, 10_000), 10_000).outcome());
    }

    @Test
    void bigSnipeExtendsToThirtySecondsWithoutStacking() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 60_000, 0);
        a.apply(pay("A", 5 * M, 1_000), 1_000);
        // 5 s vor Schluss: +20 % -> groß, Restzeit wird auf 30 s gesetzt
        Auction.Result r = a.apply(pay("B", 6 * M, 55_000), 55_000);
        assertTrue(r.extended());
        assertTrue(r.bigExtension());
        assertEquals(85_000, a.endTime);
        // Sofort noch ein großes Gebot: liegt nicht im 10-s-Fenster (30 s Rest), also keine Verlängerung
        Auction.Result r2 = a.apply(pay("A", 3 * M, 56_000), 56_000);
        assertFalse(r2.extended());
        assertEquals(85_000, a.endTime);
    }

    @Test
    void smallSnipeOnlyShortExtension() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 60_000, 0);
        a.apply(pay("A", 10 * M, 1_000), 1_000);
        // +5 % 3 s vor Schluss: klein -> Restzeit 10 s
        Auction.Result r = a.apply(pay("B", 10_500_000, 57_000), 57_000);
        assertTrue(r.extended());
        assertFalse(r.bigExtension());
        assertEquals(67_000, a.endTime);
    }

    @Test
    void bigExtensionsAreCapped() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 60_000, 0);
        a.antiSnipe.maxBigExtensions = 2;
        a.apply(pay("A", M, 1_000), 1_000);
        long t = 55_000;
        String[] who = {"B", "A", "B"};
        long[] amounts = {2 * M, 3 * M, 5 * M};
        for (int i = 0; i < 3; i++) {
            a.apply(pay(who[i], amounts[i], t), t);
            t = a.endTime - 5_000;
        }
        assertEquals(2, a.bigExtensions);
        assertEquals(1, a.smallExtensions);
    }

    @Test
    void bidThatDoesNotRaiseTopNeverExtends() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 60_000, 0);
        a.apply(pay("A", 10 * M, 1_000), 1_000);
        Auction.Result r = a.apply(pay("B", M, 58_000), 58_000);
        assertFalse(r.extended());
        assertEquals(60_000, a.endTime);
    }

    @Test
    void buyNowWithSplitPayments() {
        Auction a = Auction.buyNow(1, "x", "X", 1, 10 * M, 0, 0);
        assertEquals(Long.MAX_VALUE, a.remaining(5_000_000));
        assertEquals(Auction.Outcome.PARTIAL, a.apply(pay("A", 4 * M, 1_000), 1_000).outcome());
        assertEquals(6 * M, a.missingFor("A"));
        assertEquals(Auction.Outcome.BOUGHT, a.apply(pay("A", 6 * M, 2_000), 2_000).outcome());
        assertEquals("A", a.winner);
        assertEquals(Auction.Outcome.IGNORED, a.apply(pay("B", 10 * M, 3_000), 3_000).outcome());
    }

    @Test
    void removingPaymentRecomputes() {
        Auction a = Auction.bid(1, "x", "X", 1, 0, 60_000, 0);
        Payment wrong = pay("A", 9 * M, 1_000);
        a.apply(wrong, 1_000);
        a.apply(pay("B", 2 * M, 2_000), 2_000);
        assertTrue(a.removePayment(wrong));
        assertEquals("B", a.leader().player());
        assertEquals(2 * M, a.totalReceived());
    }

    @Test
    void overtakeReportsPreviousLeaderAndHypeCountsRecentPayments() {
        Auction a = Auction.bid(2, "minecraft:diamond", "Diamond", 1, 0, 60_000, 0);
        Auction.Result first = a.apply(pay("Anna", 2 * M, 1_000), 1_000);
        assertFalse(first.overtook());
        Auction.Result second = a.apply(pay("Ben", 3 * M, 2_000), 2_000);
        assertTrue(second.overtook());
        assertEquals("Anna", second.previousLeader());
        // Anna baut nicht auf eigene Führung aus: Ben wird überboten
        Auction.Result third = a.apply(pay("anna", 2 * M, 3_000), 3_000);
        assertEquals("Ben", third.previousLeader());
        // Eigene Führung ausbauen ist kein Überbieten
        assertNull(a.apply(pay("Anna", 1 * M, 4_000), 4_000).previousLeader());
        assertEquals(3, a.paymentsSince(4_000, 2_500));
    }
}
