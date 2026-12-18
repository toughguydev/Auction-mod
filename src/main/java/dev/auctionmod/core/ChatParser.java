package dev.auctionmod.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Erkennt Zahlungen und Einkäufe in Server-Nachrichten.
 *
 * <p>Schutz gegen gefälschte Zeilen: Die Muster sind am Anfang und Ende verankert. Eine Spielernachricht wie
 * "[Rang] Name: Mathios7 paid you $5M" passt deshalb nicht, weil davor Rang und Name stehen. Zusätzlich gibt der
 * Client nur System-Nachrichten hierher weiter, keine signierten Spieler-Chats.
 */
public final class ChatParser {
    /** Donut SMP: "Mathios7 paid you $5M". Bedrock-Spieler haben dort einen Punkt vor dem Namen. */
    public static final String DONUT_PAYMENT = "^(?<player>\\.?[A-Za-z0-9_]{1,16}) paid you \\$(?<amount>[0-9][0-9.,]*[KkMmBbTt]?)\\.?$";
    /** EssentialsX-Standard, viele andere SMPs: "$5,000 has been received from Mathios7." */
    public static final String ESSENTIALS_PAYMENT = "^\\$(?<amount>[0-9][0-9.,]*[KkMmBbTt]?) has been received from (?<player>\\.?[A-Za-z0-9_]{1,16})\\.?$";
    /** Deutsche Server (z. B. Hugo SMP): "nebix134 hat dir $ 1 gezahlt", auch "$1", "1$" und "1.000". */
    public static final String GERMAN_PAYMENT = "^(?<player>\\.?[A-Za-z0-9_]{1,16}) hat dir \\$? ?(?<amount>[0-9][0-9.,]*[KkMmBbTt]?) ?\\$? gezahlt[.!]?$";
    // Bausteine: optionaler Rang in Klammern vor dem Namen, Betrag mit oder ohne Leerzeichen/Dollar davor oder dahinter.
    private static final String RANK = "(?:[\\[(][^\\])]{1,16}[\\])] )?";
    private static final String NAME = "(?<player>\\.?[A-Za-z0-9_]{1,16})";
    private static final String AMOUNT = "\\$? ?(?<amount>[0-9](?:[0-9.,]*[0-9])?[KkMmBbTt]?) ?\\$?";

    /** Englisch, unabhängig von der Spielsprache: "Name paid you $5M", "Name has paid you $5M", "Name sent you $5M". */
    public static final String ENGLISH_ANY = "^" + RANK + NAME + " (?:has )?(?:paid|sent|given|gave) you " + AMOUNT + "[.!]?$";
    /** Englisch: "You received $5M from Name", "You have received $5M from Name". */
    public static final String ENGLISH_RECEIVED = "^(?:You (?:have )?received|Received) " + AMOUNT + " from " + RANK + NAME + "[.!]?$";
    /** Deutsch: "Name hat dir $5M gezahlt/bezahlt/überwiesen/gesendet/geschickt/gegeben". */
    public static final String GERMAN_ANY = "^" + RANK + NAME + " hat dir " + AMOUNT + " (?:gezahlt|bezahlt|überwiesen|gesendet|geschickt|gegeben)[.!]?$";
    /** Deutsch: "Du hast $5M von Name erhalten/bekommen". */
    public static final String GERMAN_RECEIVED = "^Du hast " + AMOUNT + " von " + RANK + NAME + " (?:erhalten|bekommen)[.!]?$";

    /** Donut SMP Auktionshaus: "You bought 1 Gilded Blackstone for $8.1M". */
    public static final String DONUT_PURCHASE = "^You bought (?<count>[0-9]+) (?<item>.+?) for \\$(?<amount>[0-9][0-9.,]*[KkMmBbTt]?)\\.?$";

    public record Purchase(String item, int count, long amount) {
        public long perUnit() {
            return count <= 0 ? amount : amount / count;
        }
    }

    private final List<Pattern> paymentPatterns = new ArrayList<>();
    private final List<Pattern> purchasePatterns = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    public ChatParser(List<String> paymentRegexes, List<String> purchaseRegexes) {
        compile(paymentRegexes, paymentPatterns, true);
        compile(purchaseRegexes, purchasePatterns, false);
    }

    public static ChatParser defaults() {
        return new ChatParser(defaultPaymentPatterns(), defaultPurchasePatterns());
    }

    public static List<String> defaultPaymentPatterns() {
        return List.of(DONUT_PAYMENT, ESSENTIALS_PAYMENT, GERMAN_PAYMENT, ENGLISH_ANY, ENGLISH_RECEIVED, GERMAN_ANY, GERMAN_RECEIVED);
    }

    public static List<String> defaultPurchasePatterns() {
        return List.of(DONUT_PURCHASE);
    }

    /** Muster, die nicht kompiliert werden konnten (für eine Meldung im Spiel). */
    public List<String> errors() {
        return errors;
    }

    private void compile(List<String> regexes, List<Pattern> target, boolean needsPlayer) {
        if (regexes == null) {
            return;
        }
        for (String regex : regexes) {
            try {
                Pattern p = Pattern.compile(regex);
                String s = p.pattern();
                if (!s.contains("?<amount>") || (needsPlayer && !s.contains("?<player>"))) {
                    errors.add("Muster ohne Gruppe 'amount'" + (needsPlayer ? "/'player'" : "") + ": " + regex);
                    continue;
                }
                target.add(p);
            } catch (PatternSyntaxException e) {
                errors.add("Ungültiges Muster: " + regex);
            }
        }
    }

    public Optional<Payment> parsePayment(String message, long now) {
        String line = clean(message);
        for (Pattern p : paymentPatterns) {
            Matcher m = p.matcher(line);
            if (m.matches()) {
                OptionalLong amount = Money.parse(m.group("amount"));
                if (amount.isEmpty() || amount.getAsLong() <= 0) {
                    continue;
                }
                return Optional.of(new Payment(m.group("player"), amount.getAsLong(), now, line));
            }
        }
        return Optional.empty();
    }

    public Optional<Purchase> parsePurchase(String message) {
        String line = clean(message);
        for (Pattern p : purchasePatterns) {
            Matcher m = p.matcher(line);
            if (m.matches()) {
                OptionalLong amount = Money.parse(m.group("amount"));
                if (amount.isEmpty()) {
                    continue;
                }
                int count = 1;
                String item = "";
                try {
                    count = Integer.parseInt(m.group("count"));
                } catch (IllegalArgumentException ignored) {
                    // Muster ohne count-Gruppe
                }
                try {
                    item = m.group("item").trim();
                } catch (IllegalArgumentException ignored) {
                    // Muster ohne item-Gruppe
                }
                return Optional.of(new Purchase(item, count, amount.getAsLong()));
            }
        }
        return Optional.empty();
    }

    /** Entfernt Formatierungscodes (§a), unsichtbare Zeichen und doppelte Leerzeichen. */
    public static String clean(String message) {
        if (message == null) {
            return "";
        }
        String s = message.replaceAll("§.", "");
        s = s.replaceAll("[\\u200B-\\u200D\\uFEFF]", "");
        s = s.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2007', ' ');
        return s.trim().replaceAll("\\s+", " ");
    }
}
