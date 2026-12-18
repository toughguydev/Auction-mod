package dev.auctionmod.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.auctionmod.core.AntiSnipe;
import dev.auctionmod.core.ChatParser;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Einstellungen in config/auctionmod/config.json. Alles hier lässt sich auch im Menü ändern. */
public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    // Chat-Erkennung. Eigene Muster für andere Server: Gruppen (?<player>...) und (?<amount>...) sind Pflicht.
    public List<String> paymentPatterns = new ArrayList<>(ChatParser.defaultPaymentPatterns());
    public List<String> purchasePatterns = new ArrayList<>(ChatParser.defaultPurchasePatterns());

    // Standardwerte für neue Auktionen
    public AntiSnipe antiSnipe = new AntiSnipe();
    public String defaultDuration = "60s";
    public String defaultMinBid = "";

    // Anzeige
    public boolean sounds = true;
    public float soundVolume = 0.8f;
    public boolean particles = true;
    public boolean hud = true;
    public boolean hudRight = false;
    /** Abstand der Tafel vor dem Spieler in Blöcken. */
    public double panelDistance = 3.6;
    /** Größe der Tafel (0.6 bis 1.6). */
    public double panelScale = 1.0;
    /** Höhe der Tafel relativ zur Augenhöhe in Blöcken, negativ = tiefer. */
    public double panelHeight = 0.0;
    /** LEFT, CENTER oder RIGHT: seitlich versetzt, damit das Fadenkreuz frei bleibt. */
    public String panelSide = "LEFT";
    /** Farbschema: GOLD, NEON, EIS, MINIMAL. */
    public String theme = "GOLD";
    /** Zuletzt versteigerte Items (IDs), neueste zuerst, für das Menü. */
    public List<String> recentItems = new ArrayList<>();

    /** Wie lange beendete Auktionen in der Welt stehen bleiben (Sekunden). */
    public int keepEndedSeconds = 45;

    // Blockoptik (nur lokal sichtbar)
    public boolean disguiseEnabled = false;
    /** Block-ID -> Block-ID, z. B. "minecraft:netherite_block" -> "minecraft:stone". */
    public Map<String, String> disguises = new LinkedHashMap<>();

    /** Zuletzt gesehene Einkaufspreise pro Item-Name (aus "You bought ..."), pro Stück. */
    public Map<String, Long> lastPurchasePrices = new LinkedHashMap<>();

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("auctionmod");
    }

    public static ModConfig load() {
        Path file = dir().resolve("config.json");
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                ModConfig c = GSON.fromJson(r, ModConfig.class);
                if (c != null) {
                    c.fillDefaults();
                    return c;
                }
            } catch (IOException | RuntimeException e) {
                AuctionModClient.LOG.error("Konfiguration konnte nicht gelesen werden, nutze Standardwerte", e);
            }
        }
        ModConfig c = new ModConfig();
        c.save();
        return c;
    }

    private void fillDefaults() {
        if (paymentPatterns == null || paymentPatterns.isEmpty()) {
            paymentPatterns = new ArrayList<>(ChatParser.defaultPaymentPatterns());
        }
        // Neue eingebaute Muster auch in ältere Konfigurationen übernehmen
        for (String def : ChatParser.defaultPaymentPatterns()) {
            if (!paymentPatterns.contains(def)) {
                paymentPatterns.add(def);
            }
        }
        if (purchasePatterns == null) {
            purchasePatterns = new ArrayList<>(ChatParser.defaultPurchasePatterns());
        }
        if (antiSnipe == null) {
            antiSnipe = new AntiSnipe();
        }
        if (disguises == null) {
            disguises = new LinkedHashMap<>();
        }
        if (lastPurchasePrices == null) {
            lastPurchasePrices = new LinkedHashMap<>();
        }
        if (recentItems == null) {
            recentItems = new ArrayList<>();
        }
        if (theme == null) {
            theme = "GOLD";
        }
        if (panelSide == null) {
            panelSide = "LEFT";
        }
        panelScale = Math.max(0.6, Math.min(1.6, panelScale <= 0 ? 1.0 : panelScale));
        if (defaultDuration == null) {
            defaultDuration = "60s";
        }
        if (defaultMinBid == null) {
            defaultMinBid = "";
        }
    }

    public void save() {
        try {
            Files.createDirectories(dir());
            Path tmp = dir().resolve("config.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
            Files.move(tmp, dir().resolve("config.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            AuctionModClient.LOG.error("Konfiguration konnte nicht gespeichert werden", e);
        }
    }

    /** Merkt sich ein Item als zuletzt versteigert (max. 8). */
    public void rememberItem(String itemId) {
        recentItems.remove(itemId);
        recentItems.add(0, itemId);
        while (recentItems.size() > 8) {
            recentItems.remove(recentItems.size() - 1);
        }
    }

    public static Path auctionsFile() {
        return dir().resolve("auctions.json");
    }

    public static Gson gson() {
        return GSON;
    }
}
