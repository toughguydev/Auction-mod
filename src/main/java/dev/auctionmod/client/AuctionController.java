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
    private long lastBidAt;
    private int combo;
    /** Geplante Töne: Melodien und Doppeltöne laufen über Ticks. */
    private final List<Note> notes = new java.util.ArrayList<>();

    private record Note(int at, SoundEvent sound, float pitch, float volume) {
    }

    private int tickCount;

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
        var purchase = parser.parsePurchase(line);
        purchase.ifPresent(p -> {
            if (!p.item().isEmpty()) {
                AuctionModClient.config().lastPurchasePrices.put(p.item().toLowerCase(Locale.ROOT), p.perUnit());
                AuctionModClient.config().save();
            }
        });
        if (purchase.isEmpty() && looksLikePayment(line) && now - lastUnknownHint > 5_000) {
            // Hilft bei neuen Servern: zeigt, welche Zeile nicht erkannt wurde, damit man ein Muster ergänzen kann
            lastUnknownHint = now;
            AuctionModClient.LOG.info("Mögliche Zahlung nicht erkannt: {}", ChatParser.clean(line));
            toast(Theme.text("Sieht nach Zahlung aus, wurde aber nicht erkannt: ", Theme.RED)
                .append(Theme.text("\"" + ChatParser.clean(line) + "\"", Theme.MUTED)));
        }
    }

    private long lastUnknownHint;

    /** Grobe Vorprüfung: enthält die Zeile typische Wörter einer Zahlung und eine Zahl? */
    static boolean looksLikePayment(String line) {
        String l = ChatParser.clean(line).toLowerCase(Locale.ROOT);
        boolean words = l.contains("gezahlt") || l.contains("überwiesen") || l.contains("erhalten") || l.contains("paid you")
            || l.contains("received") || l.contains("sent you");
        return words && l.matches(".*[0-9].*");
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
                    stage.onBid(r, payment);
                    stage.onEnded();
                }
                winMelody();
            }
            case DONATION -> {
                if (stage != null) {
                    stage.onBid(r, payment);
                }
                play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f);
            }
            default -> {
                if (stage != null) {
                    stage.onBid(r, payment);
                }
                // Schnelle Gebote hintereinander klingen immer höher
                combo = now - lastBidAt < 6_000 ? Math.min(combo + 1, 8) : 0;
                lastBidAt = now;
                float pitch = (float) Math.min(2.0, Math.pow(2, combo * 2 / 12.0) * 0.9);
                play(SoundEvents.NOTE_BLOCK_PLING, pitch);
                if (r.overtook()) {
                    // Überboten: kurzer Doppelton
                    schedule(0, SoundEvents.NOTE_BLOCK_BIT, 1.0f, 0.8f);
                    schedule(3, SoundEvents.NOTE_BLOCK_BIT, 1.5f, 0.8f);
                }
                if (r.extended()) {
                    schedule(5, SoundEvents.NOTE_BLOCK_BELL.value(), 0.7f, 1f);
                    schedule(9, SoundEvents.NOTE_BLOCK_BELL.value(), 0.94f, 1f);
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
        AuctionModClient.config().rememberItem(auction.itemId);
        AuctionModClient.config().save();
        markDirty();
        schedule(0, SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f, 1f);
        schedule(4, SoundEvents.NOTE_BLOCK_BELL.value(), 1.5f, 1f);
        return auction;
    }

    /** Schnell-Auktion: Item in der Hand, Standarddauer und -mindestgebot aus den Einstellungen. */
    public void quickStart() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        net.minecraft.world.item.ItemStack held = mc.player.getMainHandItem();
        if (held.isEmpty()) {
            mc.player.displayClientMessage(Theme.text("Nimm das Item für die Schnell-Auktion in die Hand.", Theme.MUTED), true);
            return;
        }
        ModConfig c = AuctionModClient.config();
        long dur = Math.max(5_000, Theme.parseDuration(c.defaultDuration));
        long min = c.defaultMinBid == null || c.defaultMinBid.isBlank() ? 0 : Money.parse(c.defaultMinBid).orElse(0);
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        String name = Disguise.bypass(() -> held.getHoverName().getString());
        Auction a = Auction.bid(0, id, name, held.getCount(), min, dur, System.currentTimeMillis());
        a.antiSnipe = c.antiSnipe.copy();
        a.stackJson = ItemStacks.encode(held);
        long per = rememberedPrice(name);
        a.itemValue = per * held.getCount();
        start(a);
        mc.player.displayClientMessage(Theme.bold("▶ Schnell-Auktion: ", Theme.accent(a))
            .append(Theme.text(a.count + "× " + name + " · " + Theme.time(dur), Theme.TEXT)), true);
    }

    public void endNow(Auction a) {
        long now = System.currentTimeMillis();
        a.endNow(now);
        AuctionStage s = stages.get(a.id);
        if (s != null) {
            s.onEnded();
        }
        winMelody();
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
            winMelody();
            if (a.winner != null) {
                toast(Theme.bold("♛ " + a.winner, Theme.MINT)
                    .append(Theme.text(" gewinnt " + a.itemName + " für ", Theme.TEXT))
                    .append(Theme.bold(Money.dollars(a.winningTotal), Theme.GOLD)));
            }
            markDirty();
        }

        // Countdown 5..1 der fokussierten Auktion: Töne steigen
        Auction focus = manager.focused();
        if (focus != null && focus.isRunning() && focus.hasTimeLimit()) {
            long rem = focus.remaining(now);
            long sec = (rem + 999) / 1000;
            if (rem <= 5_000 && rem > 0 && sec != lastBeepSecond) {
                lastBeepSecond = sec;
                float[] scale = {1.0f, 1.12f, 1.26f, 1.335f, 1.5f};
                play(SoundEvents.NOTE_BLOCK_PLING, scale[(int) Math.max(0, Math.min(4, 5 - sec))] * 0.8f);
                play(SoundEvents.NOTE_BLOCK_HAT, 1.4f);
            }
        }

        tickCount++;
        java.util.Iterator<Note> it = notes.iterator();
        while (it.hasNext()) {
            Note n = it.next();
            if (n.at() <= tickCount) {
                play(n.sound(), n.pitch(), n.volume());
                it.remove();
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
        play(sound, pitch, 1f);
    }

    private void play(SoundEvent sound, float pitch, float volume) {
        ModConfig c = AuctionModClient.config();
        if (c.sounds) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, c.soundVolume * volume));
        }
    }

    private void schedule(int delayTicks, Holder<SoundEvent> sound, float pitch, float volume) {
        schedule(delayTicks, sound.value(), pitch, volume);
    }

    private void schedule(int delayTicks, SoundEvent sound, float pitch, float volume) {
        notes.add(new Note(tickCount + delayTicks, sound, pitch, volume));
    }

    /** Kleine Siegesmelodie: Dur-Dreiklang aufwärts, dann ein voller Akkord. */
    private void winMelody() {
        float[] up = {0.75f, 0.94f, 1.12f, 1.5f};
        for (int i = 0; i < up.length; i++) {
            schedule(i * 3, SoundEvents.NOTE_BLOCK_BELL.value(), up[i], 1f);
            schedule(i * 3, SoundEvents.NOTE_BLOCK_HARP, up[i], 0.6f);
        }
        schedule(13, SoundEvents.NOTE_BLOCK_PLING, 1.5f, 1f);
        schedule(13, SoundEvents.NOTE_BLOCK_PLING, 1.12f, 0.8f);
        schedule(13, SoundEvents.NOTE_BLOCK_PLING, 0.75f, 0.8f);
        schedule(16, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.6f);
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
