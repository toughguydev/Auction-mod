package dev.auctionmod.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dauer-Eingaben ("60s", "5m", "1m30s", "1h") lesen und Restzeiten anzeigen. */
public final class Durations {
    private static final Pattern PART = Pattern.compile("([0-9]+)([hms])");

    private Durations() {
    }

    /** Millisekunden, oder 0 bei leerer oder ungültiger Eingabe. Eine reine Zahl sind Sekunden. */
    public static long parse(String raw) {
        if (raw == null) {
            return 0;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (s.isEmpty()) {
            return 0;
        }
        try {
            if (s.matches("[0-9]+")) {
                return Long.parseLong(s) * 1000L;
            }
            Matcher m = PART.matcher(s);
            long total = 0;
            int consumed = 0;
            while (m.find()) {
                if (m.start() != consumed) {
                    return 0;
                }
                long v = Long.parseLong(m.group(1));
                total += switch (m.group(2)) {
                    case "h" -> v * 3_600_000L;
                    case "m" -> v * 60_000L;
                    default -> v * 1_000L;
                };
                consumed = m.end();
            }
            return consumed == s.length() ? total : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "1:05", "0:09", "1:02:30", oder "∞" für {@link Long#MAX_VALUE}. Angefangene Sekunden zählen voll. */
    public static String format(long ms) {
        if (ms == Long.MAX_VALUE) {
            return "∞";
        }
        long s = (Math.max(0, ms) + 999) / 1000;
        long h = s / 3600;
        long m = s / 60 % 60;
        long sec = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }
}
