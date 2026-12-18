package dev.auctionmod.client;

import dev.auctionmod.client.ui.Theme;
import dev.auctionmod.client.world.AuctionStage;
import dev.auctionmod.client.world.Stages;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.AuctionManager;
import dev.auctionmod.core.ChatParser;
import dev.auctionmod.core.Money;
import dev.auctionmod.core.Payment;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Verbindet Chat, Auktionen, Tafeln, Töne und Speicherung. */
public final class AuctionController {
    private final AuctionManager manager;
    private final Stages stages = new Stages();
    private ChatParser parser;
    private boolean dirty;
    private int saveCooldown;
    private long lastBeepSecond = -1;

    public AuctionController(AuctionManager manager) {
        this.manager = manager;
        reloadParser();
    }

    public AuctionManager manager() {
        return manager;
    }

    public Stages stages() {
        return stages;
    }

    public void reloadParser() {
        ModConfig c = AuctionModClient.config();
        parser = new ChatParser(c.paymentPatterns, c.purchasePatterns);
        for (String err : parser.errors()) {
            AuctionModClient.LOG.warn(err);
        }
    }

    public ChatParser parser() {
        return parser;
    }

    public void markDirty() {
        dirty = true;
    }

    // ------------------------------------------------------------------ Chat

    /** Nur System-Nachrichten kommen hier an, keine signierten Spieler-Chats. */
    public void onSystemMessage(Component message) {
        String line = message.getString();
        long now = System.currentTimeMillis();

        Optional<Payment> payment = parser.parsePayment(line, now);
        if (payment.isPresent()) {
            handlePayment(payment.get(), now);
            return;
        }
        parser.parsePurchase(line).ifPresent(p -> {
            if (!p.item().isEmpty()) {
                AuctionModClient.config().lastPurchasePrices.put(p.item().toLowerCase(Locale.ROOT), p.perUnit());
                AuctionModClient.config().save();
            }
        });
    }

    public void handlePayment(Payment payment, long now) {
        AuctionManager.Routed routed = manager.route(payment, now);
        markDirty();
        if (routed.auction() == null) {
            toast(Theme.text("Zahlung ohne laufende Auktion: ", Theme.MUTED)
                .append(Theme.bold(payment.player + " " + Money.dollars(payment.amount), Theme.GOLD))
                .append(Theme.text(" · im Menü zuordnen", Theme.MUTED)));
            return;
        }
        Auction a = routed.auction();
        Auction.Result r = routed.result();
        AuctionStage stage = stages.get(a.id);
        switch (r.outcome()) {
            case IGNORED -> {
            }
            case BOUGHT -> {
                if (stage != null) {
                    stage.onBid(r);
                    stage.onEnded();
                }
                play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
            }
            case DONATION -> {
                if (stage != null) {
                    stage.onBid(r);
                }
                play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f);
            }
            default -> {
                if (stage != null) {
                    stage.onBid(r);
                }
                play(SoundEvents.NOTE_BLOCK_CHIME, r.outcome() == Auction.Outcome.NEW_LEADER ? 1.6f : 1.2f);
                if (r.extended()) {
                    play(SoundEvents.NOTE_BLOCK_BELL, 0.8f);
                }
            }
        }
    }

    // ------------------------------------------------------------------ Steuerung

    public Auction start(Auction auction) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            Stages.placeInFront(auction, mc.player, manager.auctions);
        }
        manager.add(auction);
        markDirty();
        play(SoundEvents.NOTE_BLOCK_BELL, 1.4f);
        return auction;
    }

    public void endNow(Auction a) {
        long now = System.currentTimeMillis();
        a.endNow(now);
        AuctionStage s = stages.get(a.id);
        if (s != null) {
            s.onEnded();
        }
        play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
        markDirty();
    }

    public void cancel(Auction a) {
        a.cancel(System.currentTimeMillis());
        markDirty();
    }

    public void remove(Auction a) {
        manager.remove(a);
        stages.rebuild(a.id);
        markDirty();
    }

    /** Setzt die Tafel einer Auktion neu vor den Spieler. */
    public void moveHere(Auction a) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Stages.placeInFront(a, mc.player, manager.auctions);
        stages.rebuild(a.id);
        markDirty();
    }

    public void tick() {
        long now = System.currentTimeMillis();
        List<Auction> ended = manager.tick(now);
        for (Auction a : ended) {
            AuctionStage s = stages.get(a.id);
            if (s != null) {
                s.onEnded();
            }
            play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
            if (a.winner != null) {
                toast(Theme.bold("♛ " + a.winner, Theme.MINT)
                    .append(Theme.text(" gewinnt " + a.itemName + " für ", Theme.TEXT))
                    .append(Theme.bold(Money.dollars(a.winningTotal), Theme.GOLD)));
            }
            markDirty();
        }

        // Ticken in den letzten 5 Sekunden der fokussierten Auktion
        Auction focus = manager.focused();
        if (focus != null && focus.hasTimeLimit()) {
            long rem = focus.remaining(now);
            long sec = rem / 1000;
            if (rem <= 5_000 && rem > 0 && sec != lastBeepSecond) {
                lastBeepSecond = sec;
                play(SoundEvents.NOTE_BLOCK_HAT, 1.0f + (5 - sec) * 0.1f);
            }
        }

        stages.tick(manager.auctions, now);

        if (dirty && --saveCooldown <= 0) {
            AuctionStore.save(manager);
            dirty = false;
            saveCooldown = 40;
        }
    }

    public void saveNow() {
        AuctionStore.save(manager);
        dirty = false;
    }

    // ------------------------------------------------------------------ Ausgabe

    private void play(SoundEvent sound, float pitch) {
        ModConfig c = AuctionModClient.config();
        if (c.sounds) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, c.soundVolume));
        }
    }

    private void play(Holder<SoundEvent> sound, float pitch) {
        play(sound.value(), pitch);
    }

    public static void toast(Component c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Theme.text("◆ ", Theme.GOLD).append(c), false);
        }
    }

    public static String suggestedDuration() {
        return AuctionModClient.config().defaultDuration;
    }

    public static long rememberedPrice(String itemName) {
        Long v = AuctionModClient.config().lastPurchasePrices.get(itemName.toLowerCase(Locale.ROOT));
        return v == null ? 0 : v;
    }
}
