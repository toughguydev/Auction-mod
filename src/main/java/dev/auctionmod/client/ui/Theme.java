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

    /** Farbschemata für Tafel, HUD und Menü-Akzente. */
    public enum Palette {
        GOLD("Gold", 0xFFC857, 0xFF8A3D, 0x4DD8FF, 0x7B6CFF, 0xE00E1116),
        NEON("Neon", 0xFF4FD8, 0x8A5CFF, 0x39FFD6, 0x2E8BFF, 0xE00C0818),
        EIS("Eis", 0x9FE8FF, 0x5A8CFF, 0xC8F7FF, 0x7FD4FF, 0xE00A1420),
        MINIMAL("Minimal", 0xF2F4F8, 0x9AA3B5, 0xD6E4FF, 0x8EA6D6, 0xF00F1012);

        public final String label;
        public final int bid;
        public final int bidDeep;
        public final int buy;
        public final int buyDeep;
        public final int panel;

        Palette(String label, int bid, int bidDeep, int buy, int buyDeep, int panel) {
            this.label = label;
            this.bid = bid;
            this.bidDeep = bidDeep;
            this.buy = buy;
            this.buyDeep = buyDeep;
            this.panel = panel;
        }

        public static Palette byName(String name) {
            for (Palette p : values()) {
                if (p.name().equalsIgnoreCase(name)) {
                    return p;
                }
            }
            return GOLD;
        }

        public Palette next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private static Palette palette = Palette.GOLD;

    public static Palette palette() {
        return palette;
    }

    public static void setPalette(String name) {
        palette = Palette.byName(name);
    }

    public static int accent(Auction a) {
        return a.mode == Auction.Mode.BUY_NOW ? palette.buy : palette.bid;
    }

    public static int accentDeep(Auction a) {
        return a.mode == Auction.Mode.BUY_NOW ? palette.buyDeep : palette.bidDeep;
    }

    public static int panel() {
        return palette.panel;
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

    /** Balken mit Farbverlauf im gefüllten Teil: links {@code from}, am Ende des Füllstands {@code to}. */
    public static MutableComponent gradientBar(double fill, int width, int from, int to, int restColor) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, fill)) * width);
        MutableComponent out = Component.empty();
        for (int i = 0; i < filled; i++) {
            float t = filled <= 1 ? 1 : (float) i / (filled - 1);
            out.append(text("▬", lerp(from, to, t)));
        }
        if (width - filled > 0) {
            out.append(text("▬".repeat(width - filled), restColor));
        }
        return out;
    }

    /** "1:05", "0:09", "1:02:30", oder "∞" ohne Zeitlimit. */
    public static String time(long ms) {
        return dev.auctionmod.core.Durations.format(ms);
    }

    /** Liest Dauer-Eingaben: "90", "90s", "5m", "1h", "1m30s". 0 bei ungültiger Eingabe. */
    public static long parseDuration(String raw) {
        return dev.auctionmod.core.Durations.parse(raw);
    }
}
