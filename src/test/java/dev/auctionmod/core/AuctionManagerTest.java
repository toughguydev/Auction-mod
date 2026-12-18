package dev.auctionmod.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AuctionManagerTest {
    private static final long M = 1_000_000L;

    @Test
    void paymentWithoutAuctionIsKeptUnassigned() {
        AuctionManager m = new AuctionManager();
        AuctionManager.Routed r = m.route(new Payment("A", M, 0, ""), 0);
        assertNull(r.auction());
        assertEquals(1, m.unassigned.size());
    }

    @Test
    void exactBuyNowPriceBeatsFocus() {
        AuctionManager m = new AuctionManager();
        Auction bid = m.add(Auction.bid(0, "x", "Bid", 1, 0, 60_000, 0));
        Auction buy = m.add(Auction.buyNow(0, "y", "Buy", 1, 3 * M, 0, 0));
        m.focusedId = bid.id;

        assertSame(buy, m.route(new Payment("A", 3 * M, 1, ""), 1).auction());
        assertEquals(Auction.State.ENDED, buy.state);
        assertSame(bid, m.route(new Payment("B", 2 * M, 2, ""), 2).auction());
    }

    @Test
    void focusDecidesBetweenBidAuctions() {
        AuctionManager m = new AuctionManager();
        Auction first = m.add(Auction.bid(0, "x", "First", 1, 0, 60_000, 0));
        Auction second = m.add(Auction.bid(0, "y", "Second", 1, 0, 60_000, 0));
        assertEquals(second.id, m.focusedId);
        assertSame(first, m.cycleFocus());
        assertSame(first, m.route(new Payment("A", M, 1, ""), 1).auction());
    }

    @Test
    void reassignMovesPaymentBetweenAuctions() {
        AuctionManager m = new AuctionManager();
        Auction first = m.add(Auction.bid(0, "x", "First", 1, 0, 60_000, 0));
        Auction second = m.add(Auction.bid(0, "y", "Second", 1, 0, 60_000, 0));
        Payment p = new Payment("A", 4 * M, 1, "");
        m.route(p, 1);
        assertEquals(4 * M, second.topBid());
        assertTrue(m.reassign(p, second, first));
        assertEquals(0, second.topBid());
        assertEquals(4 * M, first.topBid());
    }

    @Test
    void endingMovesFocusToRemainingAuction() {
        AuctionManager m = new AuctionManager();
        Auction longer = m.add(Auction.bid(0, "x", "Long", 1, 0, 120_000, 0));
        Auction shorter = m.add(Auction.bid(0, "y", "Short", 1, 0, 30_000, 0));
        assertEquals(shorter.id, m.focusedId);
        assertEquals(1, m.tick(30_000).size());
        assertEquals(longer.id, m.focusedId);
    }
}
