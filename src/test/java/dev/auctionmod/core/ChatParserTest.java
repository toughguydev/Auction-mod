package dev.auctionmod.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChatParserTest {
    private final ChatParser parser = ChatParser.defaults();

    @Test
    void donutPaymentFromScreenshot() {
        Payment p = parser.parsePayment("Mathios7 paid you $5M", 42).orElseThrow();
        assertEquals("Mathios7", p.player);
        assertEquals(5_000_000L, p.amount);
        assertEquals(42, p.time);
    }

    @Test
    void donutPaymentWithFormattingAndDecimals() {
        Payment p = parser.parsePayment("§aMohammad12 §fpaid you §a$1.5M", 0).orElseThrow();
        assertEquals("Mohammad12", p.player);
        assertEquals(1_500_000L, p.amount);
    }

    @Test
    void bedrockPlayerWithDot() {
        Payment p = parser.parsePayment(".SteveBE paid you $250K", 0).orElseThrow();
        assertEquals(".SteveBE", p.player);
    }

    @Test
    void essentialsFormat() {
        Payment p = parser.parsePayment("$5,000 has been received from Alex_99.", 0).orElseThrow();
        assertEquals("Alex_99", p.player);
        assertEquals(5_000L, p.amount);
    }

    @Test
    void ignoresFakedChatLines() {
        // Ein Spieler tippt die Zeile in den Chat: davor steht immer Name/Rang, deshalb passt das Muster nicht.
        assertTrue(parser.parsePayment("<Troll> Mathios7 paid you $5M", 0).isEmpty());
        assertTrue(parser.parsePayment("[VIP] Troll: Mathios7 paid you $5M", 0).isEmpty());
        assertTrue(parser.parsePayment("Troll » Mathios7 paid you $5M", 0).isEmpty());
        assertTrue(parser.parsePayment("Mathios7 paid you $5M lol", 0).isEmpty());
    }

    @Test
    void ignoresOwnOutgoingPayments() {
        assertTrue(parser.parsePayment("You paid Mathios7 $5M", 0).isEmpty());
        assertTrue(parser.parsePayment("Mathios7 paid you $0", 0).isEmpty());
    }

    @Test
    void donutPurchaseFromScreenshot() {
        ChatParser.Purchase p = parser.parsePurchase("You bought 1 Gilded Blackstone for $8.1M").orElseThrow();
        assertEquals("Gilded Blackstone", p.item());
        assertEquals(1, p.count());
        assertEquals(8_100_000L, p.amount());
        ChatParser.Purchase many = parser.parsePurchase("You bought 4 Powder Snow Bucket for $26.6K").orElseThrow();
        assertEquals("Powder Snow Bucket", many.item());
        assertEquals(6_650L, many.perUnit());
    }

    @Test
    void customPatternsAndErrors() {
        ChatParser custom = new ChatParser(List.of("^(?<player>\\w+) gave you (?<amount>[0-9.]+[KMB]?) coins$", "([broken"), List.of());
        assertEquals(1, custom.errors().size());
        assertEquals(2_000L, custom.parsePayment("Bob gave you 2K coins", 0).orElseThrow().amount);
    }

    @Test
    void germanServerPayment() {
        ChatParser p = ChatParser.defaults();
        var pay = p.parsePayment("nebix134 hat dir $ 1 gezahlt", 0).orElseThrow();
        assertEquals("nebix134", pay.player);
        assertEquals(1, pay.amount);
        assertEquals(5_000_000, p.parsePayment("§aMathios7 §7hat dir §a$5M §7gezahlt", 0).orElseThrow().amount);
        assertEquals(1_000, p.parsePayment("Bob hat dir $\u00A01.000 gezahlt", 0).orElseThrow().amount);
        assertEquals(250, p.parsePayment("Kid hat dir 250$ gezahlt!", 0).orElseThrow().amount);
        // Gefälscht im Spielerchat: davor steht Name und Doppelpunkt
        assertTrue(p.parsePayment("<Troll> nebix134 hat dir $ 1000 gezahlt", 0).isEmpty());
    }

    @Test
    void recognizedInEnglishAndGerman() {
        ChatParser p = ChatParser.defaults();
        String[] lines = {
            "messironald paid you $1",
            "messironald has paid you $ 1",
            "[VIP] messironald paid you $1.",
            "You received $1 from messironald",
            "You have received $1 from messironald.",
            "messironald hat dir $ 1 gezahlt",
            "messironald hat dir 1$ überwiesen",
            "Du hast $ 1 von messironald erhalten",
        };
        for (String line : lines) {
            var pay = p.parsePayment(line, 0);
            assertTrue(pay.isPresent(), line);
            assertEquals("messironald", pay.get().player, line);
            assertEquals(1, pay.get().amount, line);
        }
        // Spielerchat bleibt ausgeschlossen
        assertTrue(p.parsePayment("[VIP] Troll: messironald paid you $1000", 0).isEmpty());
        assertTrue(p.parsePayment("<Troll> You received $1000 from messironald", 0).isEmpty());
    }
}
