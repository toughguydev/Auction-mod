package dev.auctionmod.client.ui;

import dev.auctionmod.core.Auction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Gemeinsame Gestaltung: dunkle, ruhige Flächen, ein Akzent pro Modus, Rot nur in den letzten Sekunden.
 * Farben sind RGB (ohne Alpha) für Text und ARGB für Flächen.
 */
public final class Theme {
    private Theme() {
    }

    // Akzente
    public static final int GOLD = 0xFFC857;
    public static final int GOLD_DEEP = 0xFF8A3D;
    public static final int CYAN = 0x4DD8FF;
    public static final int CYAN_DEEP = 0x7B6CFF;
    public static final int MINT = 0x5CFFB0;
    public static final int RED = 0xFF5A5A;
    public static final int VIOLET = 0xB58CFF;

    // Text
    public static final int TEXT = 0xF2F4F8;
    public static final int MUTED = 0x8A93A6;
    public static final int FAINT = 0x4A5163;

    // Flächen (ARGB)
    public static final int PANEL = 0xE00E1116;
    public static final int PANEL_SOFT = 0xC0141922;
    public static final int CARD = 0xFF161B24;
    public static final int CARD_HOVER = 0xFF1D2430;
    public static final int LINE = 0xFF262E3B;
    public static final int SCRIM = 0xB0080A0E;

    public static int accent(Auction a) {
        return a.mode == Auction.Mode.BUY_NOW ? CYAN : GOLD;
    }

    public static int accentDeep(Auction a) {
        return a.mode == Auction.Mode.BUY_NOW ? CYAN_DEEP : GOLD_DEEP;
    }

    public static int argb(int rgb, int alpha) {
        return (alpha & 0xFF) << 24 | (rgb & 0xFFFFFF);
    }

    public static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    public static int lerp(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    public static Style color(int rgb) {
        return Style.EMPTY.withColor(TextColor.fromRgb(rgb & 0xFFFFFF));
    }

    public static MutableComponent text(String s, int rgb) {
        return Component.literal(s).withStyle(color(rgb));
    }

    public static MutableComponent bold(String s, int rgb) {
        return Component.literal(s).withStyle(color(rgb).withBold(true));
    }

    /** Text mit Farbverlauf von links nach rechts; {@code shift} verschiebt den Verlauf für eine Glanz-Animation. */
    public static MutableComponent gradient(String s, int from, int to, boolean bold, float shift) {
        MutableComponent out = Component.empty();
        int n = Math.max(1, s.codePointCount(0, s.length()) - 1);
        int i = 0;
        for (int offset = 0; offset < s.length(); ) {
            int cp = s.codePointAt(offset);
            float t = (float) i / n;
            float wave = (float) (0.5 + 0.5 * Math.sin((t - shift) * Math.PI * 2));
            int c = lerp(from, to, shift == 0 ? t : wave);
            out.append(Component.literal(new String(Character.toChars(cp))).withStyle(color(c).withBold(bold)));
            offset += Character.charCount(cp);
            i++;
        }
        return out;
    }

    /** Fortschrittsbalken aus Strichen: gefüllter Teil im Akzent, Rest dunkel. */
    public static MutableComponent bar(double fill, int width, int fillColor, int restColor) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, fill)) * width);
        MutableComponent out = Component.empty();
        if (filled > 0) {
            out.append(text("▬".repeat(filled), fillColor));
        }
        if (width - filled > 0) {
            out.append(text("▬".repeat(width - filled), restColor));
        }
        return out;
    }

    /** "1:05", "0:09", "1:02:30", oder "∞" ohne Zeitlimit. */
    public static String time(long ms) {
        if (ms == Long.MAX_VALUE) {
            return "∞";
        }
        long s = (ms + 999) / 1000;
        long h = s / 3600;
        long m = s / 60 % 60;
        long sec = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%d:%02d", m, sec);
    }

    /** Liest Dauer-Eingaben: "90", "90s", "5m", "1h", "1m30s". 0 bei ungültiger Eingabe. */
    public static long parseDuration(String raw) {
        if (raw == null) {
            return 0;
        }
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        if (s.isEmpty()) {
            return 0;
        }
        if (s.matches("[0-9]+")) {
            return Long.parseLong(s) * 1000L;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]+)([hms])").matcher(s);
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
    }
}
