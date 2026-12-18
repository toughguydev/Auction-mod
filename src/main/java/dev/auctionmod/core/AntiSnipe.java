package dev.auctionmod.core;

/**
 * Regeln für die Verlängerung bei Last-Second-Geboten.
 *
 * <p>Ein Gebot in den letzten {@link #windowSeconds} Sekunden, das das Top-Gebot um mindestens
 * {@link #bigThresholdPercent} % erhöht, ist ein großer Snipe: Die Restzeit wird auf {@link #bigExtendSeconds}
 * gesetzt. Kleinere Erhöhungen setzen die Restzeit auf {@link #smallExtendSeconds}. Die Restzeit wird immer
 * <em>gesetzt</em>, nicht addiert, deshalb stapeln sich Verlängerungen nicht.
 */
public final class AntiSnipe {
    public boolean enabled = true;
    public int windowSeconds = 10;
    public int bigThresholdPercent = 10;
    public int bigExtendSeconds = 30;
    public int maxBigExtensions = 2;
    public int smallExtendSeconds = 10;
    public int maxSmallExtensions = 6;

    public AntiSnipe copy() {
        AntiSnipe c = new AntiSnipe();
        c.enabled = enabled;
        c.windowSeconds = windowSeconds;
        c.bigThresholdPercent = bigThresholdPercent;
        c.bigExtendSeconds = bigExtendSeconds;
        c.maxBigExtensions = maxBigExtensions;
        c.smallExtendSeconds = smallExtendSeconds;
        c.maxSmallExtensions = maxSmallExtensions;
        return c;
    }
}
