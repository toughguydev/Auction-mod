package dev.auctionmod.client;

import dev.auctionmod.core.AuctionManager;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Speichert laufende und beendete Auktionen, damit sie einen Neustart überstehen. */
public final class AuctionStore {
    private AuctionStore() {
    }

    public static AuctionManager load() {
        Path file = ModConfig.auctionsFile();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                AuctionManager m = ModConfig.gson().fromJson(r, AuctionManager.class);
                if (m != null) {
                    if (m.auctions == null) {
                        m.auctions = new java.util.ArrayList<>();
                    }
                    if (m.unassigned == null) {
                        m.unassigned = new java.util.ArrayList<>();
                    }
                    for (var a : m.auctions) {
                        if (a.payments == null) {
                            a.payments = new java.util.ArrayList<>();
                        }
                        if (a.antiSnipe == null) {
                            a.antiSnipe = new dev.auctionmod.core.AntiSnipe();
                        }
                    }
                    return m;
                }
            } catch (IOException | RuntimeException e) {
                AuctionModClient.LOG.error("Auktionen konnten nicht geladen werden", e);
            }
        }
        return new AuctionManager();
    }

    public static void save(AuctionManager manager) {
        try {
            Path file = ModConfig.auctionsFile();
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling("auctions.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                ModConfig.gson().toJson(manager, w);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            AuctionModClient.LOG.error("Auktionen konnten nicht gespeichert werden", e);
        }
    }
}
