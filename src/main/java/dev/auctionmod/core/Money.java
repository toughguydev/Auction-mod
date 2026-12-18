package dev.auctionmod.core;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * Liest und formatiert Geldbeträge so, wie sie auf SMPs im Chat stehen: "5M", "5.0M", "$50k", "1,500", "1.2B".
 * Beträge werden als ganze Dollar in einem long gehalten.
 */
public final class Money {
    private Money() {
    }

    public static OptionalLong parse(String raw) {
        if (raw == null) {
            return OptionalLong.empty();
        }
        String s = raw.trim().replace("$", "").replace(" ", "");
        if (s.isEmpty()) {
            return OptionalLong.empty();
        }
        long multiplier = 1;
        char last = Character.toUpperCase(s.charAt(s.length() - 1));
        switch (last) {
            case 'K' -> multiplier = 1_000L;
            case 'M' -> multiplier = 1_000_000L;
            case 'B' -> multiplier = 1_000_000_000L;
            case 'T' -> multiplier = 1_000_000_000_000L;
            default -> {
            }
        }
        if (multiplier != 1) {
            s = s.substring(0, s.length() - 1);
        } else if (s.matches("[0-9]{1,3}(\\.[0-9]{3})+(,[0-9]{1,2})?")) {
            // Deutsche Schreibweise ohne Kürzel: "1.000" = tausend, "1.500,50" = 1500,50
            s = s.replace(".", "").replace(',', '.');
        }
        // Tausendertrennzeichen: "1,500,000" -> "1500000". Ein einzelnes Komma mit 1-2 Nachkommastellen ("5,5M") ist ein Dezimalkomma.
        if (s.indexOf(',') >= 0) {
            int lastComma = s.lastIndexOf(',');
            int digitsAfter = s.length() - lastComma - 1;
            boolean single = s.indexOf(',') == lastComma;
            if (single && s.indexOf('.') < 0 && digitsAfter > 0 && digitsAfter < 3) {
                s = s.replace(',', '.');
            } else {
                s = s.replace(",", "");
            }
        }
        if (s.isEmpty() || !s.matches("[0-9]+(\\.[0-9]+)?")) {
            return OptionalLong.empty();
        }
        try {
            BigDecimal value = new BigDecimal(s).multiply(BigDecimal.valueOf(multiplier));
            return OptionalLong.of(value.setScale(0, RoundingMode.HALF_UP).longValueExact());
        } catch (ArithmeticException | NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    /** Kurzform ohne Dollarzeichen: 950, 12.5K, 5M, 5.25M, 1.2B. */
    public static String format(long amount) {
        long abs = Math.abs(amount);
        String sign = amount < 0 ? "-" : "";
        if (abs < 1_000L) {
            return sign + abs;
        }
        String[] units = {"K", "M", "B", "T"};
        double value = abs;
        int unit = -1;
        while (value >= 1000 && unit < units.length - 1) {
            value /= 1000;
            unit++;
        }
        // Bis 2 Nachkommastellen, Nullen am Ende weg: 5.00M -> 5M, 5.20M -> 5.2M
        BigDecimal bd = BigDecimal.valueOf(value).setScale(value >= 100 ? 1 : 2, RoundingMode.DOWN).stripTrailingZeros();
        return sign + bd.toPlainString() + units[unit];
    }

    public static String dollars(long amount) {
        return amount < 0 ? "-$" + format(-amount) : "$" + format(amount);
    }

    /** Für Eingabefelder: "5M" bleibt lesbar, leere Eingabe ergibt 0. */
    public static long parseOrZero(String raw) {
        return parse(raw).orElse(0L);
    }

    public static String formatPlain(long amount) {
        return String.format(Locale.ROOT, "%,d", amount);
    }
}
