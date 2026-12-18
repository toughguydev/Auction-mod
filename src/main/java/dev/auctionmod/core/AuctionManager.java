package dev.auctionmod.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Verwaltet mehrere Auktionen gleichzeitig und ordnet Zahlungen zu.
 *
 * <p>Eine Zahlung trägt keine Auktionsnummer. Die Zuordnung läuft so:
 * <ol>
 *     <li>Ein laufender Sofortkauf, bei dem der Betrag genau den Restpreis dieses Spielers trifft.</li>
 *     <li>Die fokussierte Auktion (im Menü oder per Taste gewählt), wenn sie läuft.</li>
 *     <li>Die zuletzt gestartete laufende Auktion.</li>
 * </ol>
 * Läuft nichts, landet die Zahlung in der Liste "nicht zugeordnet" und kann im Menü einer Auktion zugewiesen werden.
 */
public final class AuctionManager {
    public static final int MAX_UNASSIGNED = 50;

    public record Routed(Auction auction, Auction.Result result) {
    }

    public List<Auction> auctions = new ArrayList<>();
    public List<Payment> unassigned = new ArrayList<>();
    public int nextId = 1;
    public int focusedId = -1;

    public Auction add(Auction auction) {
        auction.id = nextId++;
        auctions.add(auction);
        focusedId = auction.id;
        return auction;
    }

    public Auction get(int id) {
        for (Auction a : auctions) {
            if (a.id == id) {
                return a;
            }
        }
        return null;
    }

    public List<Auction> running() {
        List<Auction> list = new ArrayList<>();
        for (Auction a : auctions) {
            if (a.isRunning()) {
                list.add(a);
            }
        }
        return list;
    }

    public Auction focused() {
        Auction a = get(focusedId);
        return a != null && a.isRunning() ? a : null;
    }

    /** Wechselt den Fokus zur nächsten laufenden Auktion. */
    public Auction cycleFocus() {
        List<Auction> run = running();
        if (run.isEmpty()) {
            focusedId = -1;
            return null;
        }
        int idx = -1;
        for (int i = 0; i < run.size(); i++) {
            if (run.get(i).id == focusedId) {
                idx = i;
            }
        }
        Auction next = run.get((idx + 1) % run.size());
        focusedId = next.id;
        return next;
    }

    public Auction target(Payment payment) {
        List<Auction> run = running();
        if (run.isEmpty()) {
            return null;
        }
        for (Auction a : run) {
            if (a.mode == Auction.Mode.BUY_NOW && a.missingFor(payment.player) == payment.amount) {
                return a;
            }
        }
        Auction focus = focused();
        if (focus != null) {
            return focus;
        }
        return run.get(run.size() - 1);
    }

    public Routed route(Payment payment, long now) {
        Auction target = target(payment);
        if (target == null) {
            unassigned.add(payment);
            while (unassigned.size() > MAX_UNASSIGNED) {
                unassigned.remove(0);
            }
            return new Routed(null, null);
        }
        return new Routed(target, target.apply(payment, now));
    }

    /** Verschiebt eine Zahlung von einer Auktion (oder aus "nicht zugeordnet") zu einer anderen Auktion. */
    public boolean reassign(Payment payment, Auction from, Auction to) {
        if (to == null || from == to) {
            return false;
        }
        boolean removed = from == null ? unassigned.remove(payment) : from.removePayment(payment);
        if (!removed) {
            return false;
        }
        to.addPaymentQuietly(payment);
        return true;
    }

    /** @return die Auktionen, die in diesem Tick geendet haben. */
    public List<Auction> tick(long now) {
        List<Auction> ended = new ArrayList<>();
        for (Auction a : auctions) {
            if (a.tick(now)) {
                ended.add(a);
            }
        }
        if (!ended.isEmpty() && focused() == null) {
            List<Auction> run = running();
            focusedId = run.isEmpty() ? -1 : run.get(run.size() - 1).id;
        }
        return ended;
    }

    public void remove(Auction auction) {
        auctions.remove(auction);
        if (focusedId == auction.id) {
            List<Auction> run = running();
            focusedId = run.isEmpty() ? -1 : run.get(run.size() - 1).id;
        }
    }

    /** Entfernt beendete und abgebrochene Auktionen, die älter als {@code keepMs} sind. */
    public int clearFinished(long now, long keepMs) {
        int before = auctions.size();
        auctions.removeIf(a -> !a.isRunning() && now - a.endedAt >= keepMs);
        return before - auctions.size();
    }

    public long totalReceivedRunning() {
        long sum = 0;
        for (Auction a : running()) {
            sum += a.totalReceived();
        }
        return sum;
    }
}
