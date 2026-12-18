package dev.auctionmod.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Eine Auktion oder ein Sofortkauf. Jede Zahlung zählt: Bei Auktionen addieren sich die Zahlungen eines Spielers zu
 * seinem Gebot, das höchste Gebot gewinnt, und niemand bekommt Geld zurück. Beim Sofortkauf gewinnt, wer als Erster
 * den Preis erreicht.
 *
 * <p>Alle Zeiten sind Millisekunden der Systemuhr und werden von außen übergeben, damit die Logik testbar ist.
 */
public final class Auction {
    public enum Mode { BID, BUY_NOW }

    public enum State { RUNNING, ENDED, CANCELLED }

    public enum Outcome {
        /** Gebot zählt, Führung bleibt oder ändert sich nicht. */
        BID,
        /** Gebot hat die Führung übernommen oder ausgebaut. */
        NEW_LEADER,
        /** Unter dem Mindestgebot: wird als Spende gezählt. */
        DONATION,
        /** Teilzahlung beim Sofortkauf, Preis noch nicht erreicht. */
        PARTIAL,
        /** Sofortkauf-Preis erreicht, Auktion beendet. */
        BOUGHT,
        /** Auktion lief nicht mehr. */
        IGNORED
    }

    /** Ergebnis einer Zahlung, inklusive einer eventuellen Verlängerung. */
    public record Result(Outcome outcome, long playerTotal, boolean extended, boolean bigExtension, String previousLeader) {
        public Result(Outcome outcome, long playerTotal, boolean extended, boolean bigExtension) {
            this(outcome, playerTotal, extended, bigExtension, null);
        }

        /** Jemand anderes hat vorher geführt und wurde gerade überboten. */
        public boolean overtook() {
            return outcome == Outcome.NEW_LEADER && previousLeader != null;
        }
    }

    /** Zeile der Bestenliste. */
    public record Standing(String player, long total, long reachedAt) {
    }

    public int id;
    public Mode mode = Mode.BID;
    public State state = State.RUNNING;

    /** Registry-ID des Items, z. B. "minecraft:gilded_blackstone". */
    public String itemId = "minecraft:stone";
    public String itemName = "Item";
    public int count = 1;
    /** Optional: das echte Item mit Verzauberungen, Name usw. als JSON (Codec), damit die Tafel es exakt zeigt. */
    public String stackJson;

    public long minBid;
    public long buyNowPrice;
    /** Wert oder Einkaufspreis des Items, 0 = unbekannt. Für Gewinn/Verlust. */
    public long itemValue;

    public long startTime;
    /** 0 = kein Zeitlimit (nur beim Sofortkauf erlaubt). */
    public long endTime;
    public long endedAt;

    public AntiSnipe antiSnipe = new AntiSnipe();
    public int bigExtensions;
    public int smallExtensions;

    public List<Payment> payments = new ArrayList<>();
    public String winner;
    public long winningTotal;

    /** Position der Tafel in der Welt, damit sie nach einem Neustart wieder da steht. */
    public double x;
    public double y;
    public double z;
    public float yaw;
    public String dimension = "";

    private transient Map<String, Standing> totals;

    public Auction() {
    }

    public static Auction bid(int id, String itemId, String itemName, int count, long minBid, long durationMs, long now) {
        Auction a = new Auction();
        a.id = id;
        a.mode = Mode.BID;
        a.itemId = itemId;
        a.itemName = itemName;
        a.count = count;
        a.minBid = Math.max(0, minBid);
        a.startTime = now;
        a.endTime = now + Math.max(1000, durationMs);
        return a;
    }

    public static Auction buyNow(int id, String itemId, String itemName, int count, long price, long durationMs, long now) {
        Auction a = new Auction();
        a.id = id;
        a.mode = Mode.BUY_NOW;
        a.itemId = itemId;
        a.itemName = itemName;
        a.count = count;
        a.buyNowPrice = Math.max(1, price);
        a.startTime = now;
        a.endTime = durationMs > 0 ? now + durationMs : 0;
        return a;
    }

    public boolean isRunning() {
        return state == State.RUNNING;
    }

    public long remaining(long now) {
        if (endTime <= 0) {
            return Long.MAX_VALUE;
        }
        return Math.max(0, endTime - now);
    }

    public boolean hasTimeLimit() {
        return endTime > 0;
    }

    /** Anteil der verstrichenen Zeit, 0..1, für Fortschrittsbalken. */
    public double progress(long now) {
        if (endTime <= 0 || endTime <= startTime) {
            return 0;
        }
        return Math.min(1.0, Math.max(0.0, (double) (now - startTime) / (endTime - startTime)));
    }

    // ------------------------------------------------------------------ Zahlungen

    public Result apply(Payment payment, long now) {
        if (!isRunning() || (hasTimeLimit() && now >= endTime)) {
            return new Result(Outcome.IGNORED, 0, false, false);
        }
        Standing before = leader();
        long topBefore = before == null ? 0 : before.total();

        // Summen müssen vor dem Hinzufügen aufgebaut sein, sonst würde die neue Zahlung doppelt gezählt.
        totals();
        payments.add(payment);
        Standing mine = addToTotals(payment);

        if (mode == Mode.BUY_NOW) {
            if (mine.total() >= buyNowPrice) {
                finish(now, mine.player(), mine.total());
                return new Result(Outcome.BOUGHT, mine.total(), false, false);
            }
            return new Result(Outcome.PARTIAL, mine.total(), false, false);
        }

        if (minBid > 0 && mine.total() < minBid) {
            return new Result(Outcome.DONATION, mine.total(), false, false);
        }

        Standing after = leader();
        boolean leads = after != null && after.player().equalsIgnoreCase(mine.player());
        boolean raisedTop = after != null && after.total() > topBefore;

        boolean extended = false;
        boolean big = false;
        if (raisedTop && antiSnipe.enabled && hasTimeLimit()) {
            long remaining = endTime - now;
            if (remaining <= antiSnipe.windowSeconds * 1000L) {
                long increase = after.total() - topBefore;
                big = topBefore == 0 || increase * 100 >= (long) antiSnipe.bigThresholdPercent * topBefore;
                if (big && bigExtensions < antiSnipe.maxBigExtensions) {
                    extended = extendTo(now + antiSnipe.bigExtendSeconds * 1000L);
                    if (extended) {
                        bigExtensions++;
                    }
                } else {
                    big = false;
                    if (smallExtensions < antiSnipe.maxSmallExtensions) {
                        extended = extendTo(now + antiSnipe.smallExtendSeconds * 1000L);
                        if (extended) {
                            smallExtensions++;
                        }
                    }
                }
            }
        }
        String prev = before != null && leads && !before.player().equalsIgnoreCase(mine.player()) ? before.player() : null;
        return new Result(leads && raisedTop ? Outcome.NEW_LEADER : Outcome.BID, mine.total(), extended, extended && big, prev);
    }

    /** Setzt das Ende höchstens nach hinten, nie nach vorne: dadurch stapeln sich Verlängerungen nicht. */
    private boolean extendTo(long newEnd) {
        if (newEnd > endTime) {
            endTime = newEnd;
            return true;
        }
        return false;
    }

    /** Entfernt eine Zahlung (z. B. falsch zugeordnet). Gebote werden neu berechnet, die Endzeit bleibt. */
    public boolean removePayment(Payment payment) {
        boolean removed = payments.remove(payment);
        if (removed) {
            totals = null;
        }
        return removed;
    }

    /** Fügt eine Zahlung ohne Anti-Snipe hinzu, z. B. beim Umzuordnen. */
    public void addPaymentQuietly(Payment payment) {
        payments.add(payment);
        payments.sort(Comparator.comparingLong(p -> p.time));
        totals = null;
    }

    // ------------------------------------------------------------------ Zeit

    /** @return true, wenn die Auktion in diesem Aufruf beendet wurde. */
    public boolean tick(long now) {
        if (isRunning() && hasTimeLimit() && now >= endTime) {
            Standing lead = mode == Mode.BID ? leader() : null;
            finish(now, lead == null ? null : lead.player(), lead == null ? 0 : lead.total());
            return true;
        }
        return false;
    }

    public void cancel(long now) {
        if (isRunning()) {
            state = State.CANCELLED;
            endedAt = now;
        }
    }

    /** Beendet eine Auktion sofort mit dem aktuellen Stand. */
    public void endNow(long now) {
        if (isRunning()) {
            Standing lead = mode == Mode.BID ? leader() : null;
            finish(now, lead == null ? null : lead.player(), lead == null ? 0 : lead.total());
        }
    }

    private void finish(long now, String winnerName, long total) {
        state = State.ENDED;
        endedAt = now;
        winner = winnerName;
        winningTotal = total;
    }

    // ------------------------------------------------------------------ Auswertung

    private Map<String, Standing> totals() {
        if (totals == null) {
            totals = new LinkedHashMap<>();
            for (Payment p : payments) {
                addToTotals(p);
            }
        }
        return totals;
    }

    private Standing addToTotals(Payment p) {
        Map<String, Standing> map = totals();
        String key = p.player.toLowerCase(Locale.ROOT);
        Standing old = map.get(key);
        String name = old == null ? p.player : old.player();
        Standing now = new Standing(name, (old == null ? 0 : old.total()) + p.amount, p.time);
        map.put(key, now);
        return now;
    }

    /** Spieler mit dem höchsten gültigen Gebot. Bei Gleichstand gewinnt, wer den Betrag zuerst erreicht hat. */
    public Standing leader() {
        List<Standing> board = standings();
        return board.isEmpty() ? null : board.get(0);
    }

    /** Gültige Gebote (über dem Mindestgebot), absteigend sortiert. */
    public List<Standing> standings() {
        List<Standing> list = new ArrayList<>();
        for (Standing s : totals().values()) {
            if (minBid <= 0 || s.total() >= minBid || mode == Mode.BUY_NOW) {
                list.add(s);
            }
        }
        list.sort(Comparator.comparingLong(Standing::total).reversed().thenComparingLong(Standing::reachedAt));
        return list;
    }

    public long totalFor(String player) {
        Standing s = totals().get(player.toLowerCase(Locale.ROOT));
        return s == null ? 0 : s.total();
    }

    public long topBid() {
        Standing s = leader();
        return s == null ? 0 : s.total();
    }

    /** Alles, was bei dieser Auktion eingegangen ist, inklusive Spenden und Geboten der Verlierer. */
    public long totalReceived() {
        long sum = 0;
        for (Payment p : payments) {
            sum += p.amount;
        }
        return sum;
    }

    /** Spenden: Zahlungen von Spielern, die das Mindestgebot nicht erreicht haben. */
    public long donations() {
        if (mode != Mode.BID || minBid <= 0) {
            return 0;
        }
        long sum = 0;
        for (Standing s : totals().values()) {
            if (s.total() < minBid) {
                sum += s.total();
            }
        }
        return sum;
    }

    public int bidderCount() {
        return standings().size();
    }

    /** Einnahmen minus Wert des Items. Nur sinnvoll, wenn {@link #itemValue} bekannt ist. */
    public long profit() {
        return totalReceived() - itemValue;
    }

    /** Anzahl der Zahlungen in den letzten {@code windowMs} Millisekunden, für die Hype-Anzeige. */
    public int paymentsSince(long now, long windowMs) {
        int n = 0;
        for (int i = payments.size() - 1; i >= 0; i--) {
            if (now - payments.get(i).time > windowMs) {
                break;
            }
            n++;
        }
        return n;
    }

    /** Was ein Spieler beim Sofortkauf noch zahlen muss. */
    public long missingFor(String player) {
        return Math.max(0, buyNowPrice - totalFor(player));
    }
}
