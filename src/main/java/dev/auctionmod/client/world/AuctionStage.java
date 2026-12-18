package dev.auctionmod.client.world;

import com.mojang.math.Transformation;
import dev.auctionmod.client.AuctionModClient;
import dev.auctionmod.client.ItemStacks;
import dev.auctionmod.client.ui.Theme;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.Money;
import dev.auctionmod.core.Payment;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Die Tafel einer Auktion in der Welt: dunkle Platte mit Akzentkante, Status, Itemname, großer Betrag, Führender mit
 * Kopf, Zeitbalken, Top 3 in zwei Spalten und Fußzeile. Links daneben schwebt das Item über einem Neon-Ring.
 *
 * <p>Dazu kommen Effekte: aufsteigende Gebots-Ticker, "ÜBERBOTEN!", ein großer Countdown, eine Hype-Anzeige und eine
 * Gewinner-Show mit Banner, großem Kopf und Konfetti.
 *
 * <p>Alles besteht aus Display-Entities, die nur in diesem Client existieren (negative IDs, nie an den Server
 * geschickt). Andere Spieler sehen davon nichts.
 */
public final class AuctionStage {
    private static int nextId = -1_000_000;

    // Maße bei Größe 1.0, in Blöcken
    private static final float WIDTH = 2.3f;
    private static final float HEIGHT = 1.86f;
    private static final float TOP = 0.95f;
    private static final float PANEL_OFFSET = 0.45f;
    private static final float ITEM_OFFSET = 1.4f;
    private static final float PAD = 0.15f;
    private static final float ITEM_Y = 0.72f;

    private static final int HOT = 0xFF7A3D;
    private static final int RING_SEGMENTS = 18;
    private static final byte SHADOW = 1;
    private static final byte ALIGN_LEFT = 8;
    private static final byte ALIGN_RIGHT = 16;

    private final Auction auction;
    private final ClientLevel level;
    private final float s;
    private final List<Display> entities = new ArrayList<>();
    private final List<Ticker> tickers = new ArrayList<>();

    private final ItemStack stack;
    private final boolean flatItem;
    private final List<String> enchants;
    private final int nameColor;

    private Vec3 col;
    private Vec3 itemPos;
    private double top;

    private final Display.TextDisplay plate;
    private final Display.TextDisplay accent;
    private final Display.TextDisplay header;
    private final Display.TextDisplay title;
    private final Display.TextDisplay amount;
    private final Display.TextDisplay leader;
    private final Display.ItemDisplay leaderHead;
    private final Display.TextDisplay bar;
    private final Display.TextDisplay info;
    private final Display.TextDisplay rankNames;
    private final Display.TextDisplay rankAmounts;
    private final Display.TextDisplay footer;

    private final Display.ItemDisplay item;
    /** Neon-Ring aus flachen Leuchtsegmenten (Text-Displays mit farbigem Hintergrund). */
    private final Display.TextDisplay[] ring = new Display.TextDisplay[RING_SEGMENTS];
    private final Display.TextDisplay enchantLine;
    private final Display.TextDisplay countdown;
    private final Display.TextDisplay banner;
    private final Display.ItemDisplay winnerHead;

    private int age;
    private double shownAmount;
    private float pulse;
    private float spin;
    private float ringSpin;
    private int flashTicks;
    private Component flash;
    private int despawn = -1;
    private float leaderPop;
    private float countdownPop;
    private long lastCountdown = -1;
    /** Ticks seit dem Gewinn, -1 = keine Gewinner-Show. */
    private int ceremony = -1;
    private String headName = "";
    private float panelYaw;
    private int rankNamesW;
    private int rankAmountsW;
    private String winnerHeadName = "";

    public AuctionStage(Auction auction, ClientLevel level) {
        this.auction = auction;
        this.level = level;
        this.s = (float) AuctionModClient.config().panelScale;
        this.shownAmount = targetAmount();

        stack = ItemStacks.of(auction);
        // Blöcke drehen sich, flache Items (Barren, Schwerter) schauen zur Kamera, sonst wären sie zeitweise nur ein Strich
        flatItem = !(stack.getItem() instanceof net.minecraft.world.item.BlockItem);
        enchants = ItemStacks.enchantments(stack);
        nameColor = ItemStacks.rarityColor(stack, Theme.TEXT);

        plate = text(SHADOW);
        accent = text(SHADOW);
        header = text(SHADOW);
        title = text(SHADOW);
        amount = text(SHADOW);
        leader = text(SHADOW);
        bar = text(SHADOW);
        info = text(SHADOW);
        rankNames = text((byte) (SHADOW | ALIGN_LEFT));
        rankAmounts = text((byte) (SHADOW | ALIGN_RIGHT));
        footer = text(SHADOW);
        leaderHead = itemDisplay();
        leaderHead.setBillboardConstraints(Display.BillboardConstraints.FIXED);

        item = itemDisplay();
        if (flatItem) {
            item.setBillboardConstraints(Display.BillboardConstraints.FIXED);
        }
        item.setItemStack(stack);
        item.setSharedFlag(6, true);

        for (int i = 0; i < RING_SEGMENTS; i++) {
            ring[i] = text((byte) 0);
            ring[i].setBillboardConstraints(Display.BillboardConstraints.FIXED);
            ring[i].setText(Component.literal(" "));
        }
        enchantLine = text(SHADOW);
        countdown = text(SHADOW);
        banner = text(SHADOW);
        winnerHead = itemDisplay();
        winnerHead.setBillboardConstraints(Display.BillboardConstraints.FIXED);

        layout();
        initStaticText();
        if (auction.state == Auction.State.ENDED && auction.winner != null) {
            // Schon beendet (z. B. nach Neustart): Show ohne Konfetti zeigen
            ceremony = 200;
        }
        for (Display d : entities) {
            level.addEntity(d);
        }
        // Inhalt sofort setzen, damit nichts leer aufblitzt
        refreshText(System.currentTimeMillis());
        animate(System.currentTimeMillis());
    }

    public Auction auction() {
        return auction;
    }

    public ClientLevel level() {
        return level;
    }

    // ------------------------------------------------------------------ Aufbau

    private Display.TextDisplay text(byte flags) {
        Display.TextDisplay d = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        setup(d);
        d.setBillboardConstraints(Display.BillboardConstraints.FIXED);
        d.setLineWidth(2000);
        d.setBackgroundColor(0);
        d.setFlags(flags);
        return d;
    }

    private Display.ItemDisplay itemDisplay() {
        Display.ItemDisplay d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
        setup(d);
        d.setBillboardConstraints(Display.BillboardConstraints.FIXED);
        d.setItemTransform(ItemDisplayContext.FIXED);
        return d;
    }

    private void setup(Display d) {
        d.setId(nextId--);
        d.setBrightnessOverride(new Brightness(15, 15));
        d.setViewRange(2.0f);
        d.setTransformationInterpolationDuration(1);
        entities.add(d);
    }

    /**
     * Feste Drehung: parallel zum Bildschirm, so wie der Spieler beim Aufstellen geschaut hat. Früher drehte sich
     * jedes Teil bei jeder Kopfbewegung zur Kamera, das sah zappelig aus.
     */
    private float facing() {
        return auction.yaw - 180f;
    }

    private static void face(Display d, float yRot) {
        d.setYRot(yRot);
        d.yRotO = yRot;
    }

    private Vec3 forward() {
        double r = Math.toRadians(auction.yaw);
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }

    private Vec3 right() {
        double r = Math.toRadians(auction.yaw);
        return new Vec3(-Math.cos(r), 0, -Math.sin(r));
    }

    /** Positionen aller Teile relativ zum Anker der Auktion. */
    private void layout() {
        Vec3 anchor = new Vec3(auction.x, auction.y, auction.z);
        col = anchor.add(right().scale(PANEL_OFFSET * s));
        top = auction.y + TOP * s;

        // Platte minimal hinter den Texten, damit sich nichts überlagert
        Vec3 back = col.add(forward().scale(0.03));
        plate.setPos(back.x, top - HEIGHT * s, back.z);
        Vec3 back2 = col.add(forward().scale(0.02));
        accent.setPos(back2.x, top - 0.035 * s, back2.z);

        place(header, col, 0.075, 0.42f, 1);
        place(title, col, 0.205, 0.55f, 1);
        place(amount, col, 0.365, 1.6f, 1);
        place(leader, col, 0.80, 0.62f, 1);
        place(leaderHead, col, 0.80, 0.62f, 1);
        place(bar, col, 0.99, 0.5f, 1);
        place(info, col, 1.125, 0.48f, 1);
        place(rankNames, col, 1.285, 0.46f, 3);
        place(rankAmounts, col, 1.285, 0.46f, 3);
        place(footer, col, 1.69, 0.36f, 1);
        place(banner, col, -0.06, 0.0f, 0);

        itemPos = anchor.subtract(right().scale(ITEM_OFFSET * s));
        item.setPos(itemPos.x, top - ITEM_Y * s, itemPos.z);
        for (Display.TextDisplay seg : ring) {
            seg.setPos(itemPos.x, top - (ITEM_Y + 0.5) * s, itemPos.z);
        }
        countdown.setPos(itemPos.x, top - 0.15 * s, itemPos.z);
        winnerHead.setPos(itemPos.x, top + 0.05 * s, itemPos.z);
        // Alles schaut fest zum Spieler: nichts dreht oder wackelt mehr, wenn man sich umsieht
        panelYaw = facing();
        for (Display d : entities) {
            face(d, panelYaw);
        }
        for (Display.TextDisplay seg : ring) {
            face(seg, 0);
        }
        int lines = Math.min(4, Math.max(1, enchants.size()));
        enchantLine.setPos(itemPos.x, top - (ITEM_Y + 0.6 + lines * 0.25 * 0.36) * s, itemPos.z);
    }

    /** Setzt einen Text so, dass seine Oberkante {@code topOffset} unter der Tafelkante liegt. */
    private void place(Display d, Vec3 at, double topOffset, float scale, int lines) {
        d.setPos(at.x, top - (topOffset + lines * 0.25 * scale) * s, at.z);
    }

    private void initStaticText() {
        Font font = Minecraft.getInstance().font;
        int spaceW = Math.max(1, font.width(" "));
        float plateScale = HEIGHT / (8 * 0.25f);
        String plateLine = " ".repeat(Math.max(1, Math.round(WIDTH / (0.025f * plateScale) / spaceW)));
        plate.setText(Component.literal((plateLine + "\n").repeat(7) + plateLine));
        plate.setBackgroundColor(Theme.panel());
        String accentLine = " ".repeat(Math.max(1, Math.round(WIDTH / (0.025f * 0.14f) / spaceW)));
        accent.setText(Component.literal(accentLine));


        if (!enchants.isEmpty()) {
            MutableComponent c = Component.empty();
            int n = Math.min(enchants.size(), enchants.size() > 4 ? 3 : 4);
            for (int i = 0; i < n; i++) {
                if (i > 0) {
                    c.append("\n");
                }
                c.append(Theme.text(enchants.get(i), 0xC9A8FF));
            }
            if (enchants.size() > n) {
                c.append("\n").append(Theme.text("+" + (enchants.size() - n) + " weitere", Theme.MUTED));
            }
            enchantLine.setText(c);
        }
    }

    // ------------------------------------------------------------------ Ereignisse

    public void onBid(Auction.Result result, Payment payment) {
        pulse = 1f;
        spin += 40f;
        boolean donation = result.outcome() == Auction.Outcome.DONATION;
        if (payment != null) {
            addTicker(payment, donation);
        }
        if (result.extended()) {
            int secs = result.bigExtension() ? auction.antiSnipe.bigExtendSeconds : auction.antiSnipe.smallExtendSeconds;
            flash(Theme.bold("⚡ SNIPE-SCHUTZ · +" + secs + "s", Theme.VIOLET), 60);
        } else if (result.overtook()) {
            flash(Theme.bold("⚔ ÜBERBOTEN!", Theme.RED).append(Theme.text("  " + result.previousLeader() + " ist raus", Theme.MUTED)), 50);
        } else if (donation) {
            flash(Theme.bold("♥ SPENDE · DANKE!", Theme.VIOLET), 50);
        }
        if (result.overtook()) {
            leaderPop = 1f;
            burst(ParticleTypes.FLAME, 14, 0.07);
        }
        burst(donation ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ELECTRIC_SPARK, 14, 0.35);
    }

    public void onEnded() {
        pulse = 1.4f;
        if (auction.winner != null) {
            ceremony = 0;
            burst(ParticleTypes.TOTEM_OF_UNDYING, 60, 0.6);
            burst(ParticleTypes.FIREWORK, 30, 0.3);
        }
    }

    public void flash(Component text, int ticks) {
        flash = text;
        flashTicks = ticks;
    }

    private boolean particles() {
        return AuctionModClient.config().particles;
    }

    private void burst(ParticleOptions type, int count, double speed) {
        if (!particles()) {
            return;
        }
        var rnd = level.getRandom();
        for (int i = 0; i < count; i++) {
            double vx = (rnd.nextDouble() - 0.5) * speed;
            double vy = rnd.nextDouble() * speed * 0.8;
            double vz = (rnd.nextDouble() - 0.5) * speed;
            level.addParticle(type, itemPos.x, top - ITEM_Y * s + 0.4, itemPos.z, vx, vy, vz);
        }
    }

    private void confetti() {
        if (!particles()) {
            return;
        }
        var rnd = level.getRandom();
        int[] colors = {Theme.accent(auction), Theme.accentDeep(auction), Theme.MINT, Theme.VIOLET, 0xFFFFFF};
        Vec3 r = right();
        for (int i = 0; i < 4; i++) {
            double off = (rnd.nextDouble() - 0.35) * (WIDTH + ITEM_OFFSET) * s;
            Vec3 p = col.add(r.scale(off));
            int c = colors[rnd.nextInt(colors.length)];
            level.addParticle(new DustParticleOptions(c, 1.2f), p.x, top + 0.5 + rnd.nextDouble() * 0.4, p.z, 0, -0.05, 0);
        }
    }

    /** Lässt die Tafel klein werden und dann verschwinden. */
    public void despawn() {
        if (despawn < 0) {
            despawn = 10;
        }
    }

    public boolean isGone() {
        return despawn == 0;
    }

    public void remove() {
        for (Ticker t : tickers) {
            removeEntity(t.d);
        }
        tickers.clear();
        for (Display d : entities) {
            removeEntity(d);
        }
    }

    private void removeEntity(Display d) {
        if (level.getEntity(d.getId()) != null) {
            level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
        }
    }

    // ------------------------------------------------------------------ Ticker

    /** Ein Betrag, der über der Tafel aufsteigt und verblasst. */
    private static final class Ticker {
        final Display.TextDisplay d;
        int age;
        float lift;

        Ticker(Display.TextDisplay d) {
            this.d = d;
        }
    }

    private void addTicker(Payment p, boolean donation) {
        Display.TextDisplay d = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        d.setId(nextId--);
        d.setBrightnessOverride(new Brightness(15, 15));
        d.setViewRange(2.0f);
        d.setTransformationInterpolationDuration(1);
        d.setBillboardConstraints(Display.BillboardConstraints.FIXED);
        d.setBackgroundColor(0);
        d.setFlags(SHADOW);
        d.setLineWidth(2000);
        MutableComponent c = donation
            ? Theme.bold("♥ +$" + Money.format(p.amount), Theme.VIOLET)
            : Theme.bold("+$" + Money.format(p.amount), Theme.accent(auction));
        d.setText(c.append(Theme.text("  " + p.player, Theme.TEXT)));
        d.setPos(col.x, top + 0.04 * s, col.z);
        face(d, panelYaw);
        for (Ticker t : tickers) {
            t.lift += 0.16f;
        }
        Ticker t = new Ticker(d);
        tickers.add(t);
        level.addEntity(d);
        while (tickers.size() > 4) {
            removeEntity(tickers.remove(0).d);
        }
        tickTicker(t);
    }

    private void tickTickers() {
        Iterator<Ticker> it = tickers.iterator();
        while (it.hasNext()) {
            Ticker t = it.next();
            t.age++;
            if (t.age > 50 || despawn >= 0) {
                removeEntity(t.d);
                it.remove();
            } else {
                tickTicker(t);
            }
        }
    }

    private void tickTicker(Ticker t) {
        float k = Math.min(1f, t.age / 40f);
        float rise = (easeOut(k) * 0.45f + t.lift) * s;
        float pop = t.age < 6 ? 0.6f + 0.4f * easeOutBack(t.age / 6f) : 1f;
        int alpha = t.age > 36 ? Math.max(8, 255 - (t.age - 36) * 17) : 255;
        t.d.setTextOpacity((byte) alpha);
        float sc = 0.5f * s * pop;
        transform(t.d, new Vector3f(0, rise, 0), new Quaternionf(), new Vector3f(sc, sc, sc));
    }

    // ------------------------------------------------------------------ Animation

    public void tick(long now) {
        age++;
        if (despawn > 0) {
            despawn--;
        }
        if (flashTicks > 0) {
            flashTicks--;
        }
        if (ceremony >= 0) {
            ceremony++;
            if (ceremony < 70) {
                confetti();
            }
        }

        long target = targetAmount();
        // Zahl läuft weich zum neuen Betrag hoch
        double diff = target - shownAmount;
        shownAmount = Math.abs(diff) < Math.max(1, target * 0.002) ? target : shownAmount + diff * 0.22;

        pulse = Math.max(0, pulse - 0.07f);
        leaderPop = Math.max(0, leaderPop - 0.06f);
        countdownPop = Math.max(0, countdownPop - 0.12f);

        long cd = countdownValue(now);
        if (cd != lastCountdown) {
            lastCountdown = cd;
            if (cd > 0) {
                countdownPop = 1f;
                burst(ParticleTypes.END_ROD, 6, 0.12);
            }
        }

        if (hype(now) && age % 5 == 0 && particles()) {
            var rnd = level.getRandom();
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = 0.38 * s;
            level.addParticle(ParticleTypes.FLAME, itemPos.x + Math.cos(a) * r, top - (ITEM_Y + 0.48) * s, itemPos.z + Math.sin(a) * r, 0, 0.03, 0);
        }

        refreshText(now);
        animate(now);
        tickTickers();
    }

    private long targetAmount() {
        if (auction.mode == Auction.Mode.BUY_NOW) {
            return auction.buyNowPrice;
        }
        if (auction.state == Auction.State.ENDED) {
            return auction.winningTotal;
        }
        return auction.topBid();
    }

    /** 5..1 in den letzten fünf Sekunden, sonst 0. */
    private long countdownValue(long now) {
        if (!auction.isRunning() || !auction.hasTimeLimit()) {
            return 0;
        }
        long rem = auction.remaining(now);
        return rem > 0 && rem <= 5_000 ? (rem + 999) / 1000 : 0;
    }

    private boolean hype(long now) {
        return auction.isRunning() && auction.paymentsSince(now, 20_000) >= 4;
    }

    private float intro() {
        float v = easeOutBack(Math.min(1f, age / 12f));
        if (despawn >= 0) {
            v *= despawn / 10f;
        }
        return Math.max(0.001f, v);
    }

    private boolean finalSeconds(long now) {
        return auction.isRunning() && auction.hasTimeLimit() && auction.remaining(now) <= 10_000;
    }

    private void animate(long now) {
        float k = intro() * s;
        Font font = Minecraft.getInstance().font;

        float plateScale = HEIGHT / (8 * 0.25f);
        scale(plate, plateScale * k);
        scale(accent, 0.14f * k);
        scale(header, 0.42f * k);
        scale(title, 0.55f * k);
        float beat = finalSeconds(now) ? (float) Math.max(0, Math.sin((now % 1000) / 1000.0 * Math.PI)) * 0.06f : 0f;
        scale(amount, 1.6f * k * (1 + 0.22f * easeOut(pulse) + beat));
        scale(bar, 0.5f * k);
        scale(info, 0.48f * k);
        scale(footer, 0.36f * k);

        // Führender mit Kopf: Kopf und Name zusammen mittig
        float ls = 0.62f * k * (1 + 0.35f * easeOut(leaderPop));
        boolean head = !headName.isEmpty();
        float textW = font.width(leader.getText()) * 0.025f * ls;
        float headW = head ? 0.34f * k : 0;
        float gap = head ? 0.08f * k : 0;
        float groupW = headW + gap + textW;
        transform(leader, new Vector3f(groupW / 2 - textW / 2, 0, 0), new Quaternionf(), new Vector3f(ls, ls, ls));
        float hs = head ? 0.38f * k * (1 + 0.3f * easeOut(leaderPop)) : 0.0001f;
        transform(leaderHead, new Vector3f(-groupW / 2 + headW / 2, 0.11f * 0.62f * k, 0), new Quaternionf(), new Vector3f(hs, hs, hs));

        // Bestenliste: Namen links, Beträge rechts
        float rs = 0.46f * k;
        float inner = (WIDTH / 2 - PAD) * k;
        float nw = rankNamesW * 0.025f * rs;
        float aw = rankAmountsW * 0.025f * rs;
        transform(rankNames, new Vector3f(-inner + nw / 2, 0, 0), new Quaternionf(), new Vector3f(rs, rs, rs));
        transform(rankAmounts, new Vector3f(inner - aw / 2, 0, 0), new Quaternionf(), new Vector3f(rs, rs, rs));

        // Item: dreht sich, schwebt, pulsiert bei Geboten; in der Gewinner-Show schneller und höher
        boolean show = ceremony >= 0 && ceremony < 120;
        float speed = auction.isRunning() ? 3.0f : show ? 9.0f : 5.0f;
        spin = (spin + speed + pulse * 10f) % 360f;
        float bob = (float) Math.sin(age * (show ? 0.2 : 0.09)) * (show ? 0.1f : 0.06f) * s;
        float is = 0.95f * k * (1 + 0.30f * easeOut(pulse));
        Quaternionf rot = flatItem
            ? new Quaternionf().rotationY((float) Math.toRadians(Math.sin(age * 0.05) * 18 + pulse * 25 + (show ? spin : 0)))
            : new Quaternionf().rotationY((float) Math.toRadians(spin));
        transform(item, new Vector3f(0, bob, 0), rot, new Vector3f(is, is, is));

        // Neon-Ring unter dem Item, flach liegend und langsam drehend
        boolean hot = hype(now);
        ringSpin = (ringSpin + (hot ? 4f : 1.5f)) % 360f;
        float ringPulse = 1 + 0.12f * easeOut(pulse);
        int ringColor = finalSeconds(now) && (now / 250) % 2 == 0 ? Theme.RED : hot ? HOT : pulse > 0.3f ? Theme.MINT : Theme.accent(auction);
        ringTransform(font, 0.42f * k * ringPulse, ringSpin, ringColor);

        scale(enchantLine, 0.36f * k);

        // Countdown 5..1 über dem Item
        long cd = countdownValue(now);
        if (cd > 0) {
            int c = Theme.lerp(Theme.accent(auction), Theme.RED, (5 - cd) / 4f);
            setText(countdown, Theme.bold(String.valueOf(cd), c));
            float cs = (2.0f + 1.4f * easeOut(countdownPop)) * k;
            scale(countdown, cs);
        } else {
            setText(countdown, Component.empty());
            scale(countdown, 0.0001f);
        }

        // Gewinner-Show: Banner über der Tafel, großer Kopf über dem Item
        if (ceremony >= 0 && auction.winner != null) {
            float bk = easeOutBack(Math.min(1f, ceremony / 14f)) * intro() * s;
            float wobble = ceremony < 120 ? (float) Math.sin(ceremony * 0.25) * 0.04f : 0;
            scale(banner, 0.75f * bk * (1 + wobble));
            if (!winnerHeadName.equalsIgnoreCase(auction.winner)) {
                winnerHeadName = auction.winner;
                winnerHead.setItemStack(head(auction.winner));
            }
            float ws = 0.9f * bk;
            Quaternionf wr = new Quaternionf().rotationY((float) Math.toRadians(Math.sin(ceremony * 0.08) * 25));
            transform(winnerHead, new Vector3f(0, (float) Math.sin(ceremony * 0.12) * 0.05f * s, 0), wr, new Vector3f(ws, ws, ws));
        } else {
            scale(banner, 0.0001f);
            scale(winnerHead, 0.0001f);
        }

        int glow = Theme.accent(auction);
        if (finalSeconds(now)) {
            glow = (now / 250) % 2 == 0 ? Theme.RED : Theme.accent(auction);
        } else if (hot) {
            glow = HOT;
        } else if (pulse > 0.3f || auction.state == Auction.State.ENDED) {
            glow = Theme.MINT;
        }
        item.setGlowColorOverride(glow);
        accent.setBackgroundColor(Theme.opaque(finalSeconds(now) ? Theme.RED : hot ? HOT : Theme.accent(auction)));
    }

    /**
     * Legt die Segmente flach im Kreis aus. Jedes Segment ist ein Leerzeichen mit farbigem Hintergrund, also ein
     * scharfes Rechteck. Ein heller "Lauflicht"-Bereich wandert mit der Drehung um den Ring.
     */
    private void ringTransform(Font font, float radius, float angle, int color) {
        float spaceW = Math.max(1, font.width(" "));
        // Hintergrund eines Leerzeichens: (Breite + 1) x 10 Pixel
        float quadW = (spaceW + 1) * 0.025f;
        float quadH = 10 * 0.025f;
        float arc = (float) (2 * Math.PI * radius / RING_SEGMENTS);
        float len = arc * 0.72f;
        float thick = 0.075f * s;
        int deep = Theme.accentDeep(auction);
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float a = (float) Math.toRadians(angle) + (float) (2 * Math.PI * i / RING_SEGMENTS);
            Matrix4f m = new Matrix4f()
                .rotateY(a)
                .translate(0, 0, radius)
                .rotateX((float) (-Math.PI / 2))
                .scale(len / quadW, thick / quadH, 1)
                .translate(-0.0125f, -0.1125f, 0);
            ring[i].setTransformation(new Transformation(m));
            ring[i].setTransformationInterpolationDelay(0);
            // Lauflicht: Segmente nahe der Spitze leuchten heller
            float head = (float) ((i - age * 0.35) % RING_SEGMENTS + RING_SEGMENTS) % RING_SEGMENTS / RING_SEGMENTS;
            int c = Theme.lerp(deep, color, (float) Math.pow(head, 2.2));
            ring[i].setBackgroundColor(Theme.argb(c, 0x90 + (int) (0x6F * head)));
        }
    }

    private static ItemStack head(String player) {
        ItemStack h = new ItemStack(Items.PLAYER_HEAD);
        h.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(player));
        return h;
    }

    private static float easeOut(float t) {
        t = Math.max(0, Math.min(1, t));
        return 1 - (1 - t) * (1 - t);
    }

    /** Kurz über das Ziel hinaus, dann einrasten. */
    private static float easeOutBack(float t) {
        float c1 = 1.70158f;
        float c3 = c1 + 1;
        return 1 + c3 * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2);
    }

    private void scale(Display d, float sc) {
        transform(d, new Vector3f(), new Quaternionf(), new Vector3f(sc, sc, sc));
    }

    private void transform(Display d, Vector3f translation, Quaternionf rotation, Vector3f scale) {
        d.setTransformation(new Transformation(translation, rotation, scale, new Quaternionf()));
        d.setTransformationInterpolationDelay(0);
    }

    private static void setText(Display.TextDisplay d, Component c) {
        if (!c.equals(d.getText())) {
            d.setText(c);
        }
    }

    // ------------------------------------------------------------------ Inhalte

    private void refreshText(long now) {
        boolean last = finalSeconds(now);
        int acc = Theme.accent(auction);
        int accDeep = Theme.accentDeep(auction);
        float shine = (age % 80) / 80f;

        // Kopfzeile
        Component head;
        if (flashTicks > 0 && flash != null) {
            head = flash;
        } else if (auction.state == Auction.State.ENDED) {
            head = Theme.bold("✔ BEENDET", Theme.MINT).append(Theme.text("  ·  #" + auction.id, Theme.MUTED));
        } else if (auction.state == Auction.State.CANCELLED) {
            head = Theme.bold("✖ ABGEBROCHEN", Theme.RED).append(Theme.text("  ·  #" + auction.id, Theme.MUTED));
        } else if (last) {
            head = Theme.bold((age / 5) % 2 == 0 ? "● LETZTE SEKUNDEN" : "○ LETZTE SEKUNDEN", Theme.RED);
        } else {
            String label = auction.mode == Auction.Mode.BUY_NOW ? "SOFORTKAUF" : "LIVE AUKTION";
            head = Theme.text((age / 10) % 2 == 0 ? "● " : "○ ", Theme.RED)
                .append(Theme.gradient(label, acc, accDeep, true, shine))
                .append(Theme.text("  ·  #" + auction.id, Theme.MUTED));
        }
        setText(header, head);

        String count = auction.count > 1 ? auction.count + "× " : "";
        setText(title, Theme.bold(count + auction.itemName, nameColor));

        // Großer Betrag
        long shown = Math.round(shownAmount);
        int amountColor = pulse > 0.25f ? Theme.lerp(acc, Theme.MINT, pulse) : last ? Theme.lerp(Theme.RED, Theme.TEXT, 0.15f) : acc;
        if (auction.state == Auction.State.ENDED) {
            amountColor = Theme.MINT;
        }
        if (auction.mode == Auction.Mode.BID && auction.state == Auction.State.RUNNING && auction.topBid() == 0) {
            long start = auction.minBid > 0 ? auction.minBid : 0;
            setText(amount, Theme.bold("$" + Money.format(start), Theme.FAINT));
        } else {
            setText(amount, Theme.bold("$" + Money.format(shown), amountColor));
        }

        setText(leader, leaderLine());
        String who = leaderName();
        if (!who.equalsIgnoreCase(headName)) {
            headName = who;
            leaderHead.setItemStack(who.isEmpty() ? ItemStack.EMPTY : head(who));
        }

        // Zeitbalken mit Verlauf: Akzent -> Orange -> Rot, je weniger Zeit bleibt
        double fill = auction.hasTimeLimit() ? 1 - auction.progress(now) : 1;
        if (!auction.isRunning()) {
            fill = auction.state == Auction.State.ENDED ? 1 : 0;
        }
        Font font = Minecraft.getInstance().font;
        int dashW = Math.max(1, font.width("▬"));
        int dashes = Math.max(8, Math.round((WIDTH - 2 * PAD) / (0.025f * 0.50f) / dashW));
        if (!auction.isRunning()) {
            int c = auction.state == Auction.State.ENDED ? Theme.MINT : Theme.RED;
            setText(bar, Theme.bar(fill, dashes, c, Theme.FAINT));
        } else {
            float heat = (float) (1 - fill);
            int end = heat < 0.5f ? Theme.lerp(acc, accDeep, heat * 2) : Theme.lerp(accDeep, Theme.RED, (heat - 0.5f) * 2);
            setText(bar, Theme.gradientBar(fill, dashes, acc, end, Theme.FAINT));
        }

        setText(info, infoLine(now, last));
        rankText();
        setText(footer, footerLine());

        if (auction.winner != null) {
            String label = auction.mode == Auction.Mode.BUY_NOW ? " VERKAUFT " : " GEWONNEN ";
            setText(banner, Theme.bold("♛", Theme.GOLD).append(Theme.gradient(label, acc, accDeep, true, shine)).append(Theme.bold("♛", Theme.GOLD)));
        }
    }

    private String leaderName() {
        if (auction.state == Auction.State.ENDED) {
            return auction.winner == null ? "" : auction.winner;
        }
        if (auction.mode == Auction.Mode.BUY_NOW) {
            return "";
        }
        var lead = auction.leader();
        return lead == null ? "" : lead.player();
    }

    private Component leaderLine() {
        if (auction.mode == Auction.Mode.BUY_NOW) {
            if (auction.state == Auction.State.ENDED && auction.winner != null) {
                return Theme.text("Gekauft von ", Theme.MUTED).append(Theme.bold(auction.winner, Theme.MINT));
            }
            return Theme.text("Wer zuerst zahlt, gewinnt", Theme.MUTED);
        }
        var lead = auction.leader();
        if (auction.state == Auction.State.ENDED) {
            return auction.winner == null
                ? Theme.text("Keine Gebote", Theme.MUTED)
                : Theme.text("Gewinner ", Theme.MUTED).append(Theme.bold(auction.winner, Theme.MINT));
        }
        if (lead == null) {
            return Theme.text("Noch keine Gebote", Theme.MUTED);
        }
        int c = leaderPop > 0.2f ? Theme.lerp(Theme.TEXT, Theme.accent(auction), leaderPop) : Theme.TEXT;
        return Theme.text("♛ ", Theme.accent(auction)).append(Theme.bold(lead.player(), c));
    }

    private Component infoLine(long now, boolean last) {
        MutableComponent c = Component.empty();
        if (auction.isRunning()) {
            c.append(Theme.text("⌚ ", last ? Theme.RED : Theme.MUTED))
                .append(Theme.bold(Theme.time(auction.remaining(now)), last ? Theme.RED : Theme.TEXT));
            if (auction.mode == Auction.Mode.BID && auction.minBid > 0) {
                c.append(Theme.text("   MIN ", Theme.MUTED)).append(Theme.bold(Money.dollars(auction.minBid), Theme.TEXT));
            }
            if (auction.mode == Auction.Mode.BID && auction.bigExtensions + auction.smallExtensions > 0) {
                c.append(Theme.text("   ⚡" + (auction.bigExtensions + auction.smallExtensions), Theme.VIOLET));
            }
            if (hype(now)) {
                c.append(Theme.bold((age / 6) % 2 == 0 ? "   ▲ HEISS" : "   △ HEISS", HOT));
            }
        } else if (auction.itemValue > 0) {
            long p = auction.profit();
            c.append(Theme.text("Erlös ", Theme.MUTED)).append(Theme.bold(Money.dollars(auction.totalReceived()), Theme.TEXT))
                .append(Theme.text("   " + (p >= 0 ? "Gewinn " : "Verlust "), Theme.MUTED))
                .append(Theme.bold((p >= 0 ? "+" : "") + Money.dollars(p), p >= 0 ? Theme.MINT : Theme.RED));
        } else {
            c.append(Theme.text("Erlös ", Theme.MUTED)).append(Theme.bold(Money.dollars(auction.totalReceived()), Theme.TEXT));
        }
        return c;
    }

    private void rankText() {
        var list = auction.standings();
        int[] colors = {Theme.GOLD, 0xC9D1E0, 0xD39465};
        Font font = Minecraft.getInstance().font;
        MutableComponent names = Component.empty();
        MutableComponent amounts = Component.empty();
        int nw = 0;
        int aw = 0;
        for (int i = 0; i < 3; i++) {
            if (i > 0) {
                names.append("\n");
                amounts.append("\n");
            }
            MutableComponent n;
            MutableComponent a;
            if (i < list.size()) {
                var st = list.get(i);
                n = Theme.bold((i + 1) + "  ", colors[i]).append(Theme.text(st.player(), i == 0 ? Theme.TEXT : 0xC4CAD6));
                a = Theme.bold(Money.dollars(st.total()), i == 0 ? Theme.accent(auction) : Theme.MUTED);
            } else {
                n = Theme.text((i + 1) + "  —", Theme.FAINT);
                a = Theme.text(" ", Theme.FAINT);
            }
            nw = Math.max(nw, font.width(n));
            aw = Math.max(aw, font.width(a));
            names.append(n);
            amounts.append(a);
        }
        rankNamesW = nw;
        rankAmountsW = aw;
        setText(rankNames, names);
        setText(rankAmounts, amounts);
    }

    private Component footerLine() {
        MutableComponent c = Component.empty();
        String me = Minecraft.getInstance().getUser().getName();
        int bidders = auction.bidderCount();
        long don = auction.donations();
        if (!auction.isRunning()) {
            c.append(Theme.text(bidders + " Bieter", Theme.MUTED));
            if (don > 0) {
                c.append(Theme.text("  ·  ♥ ", Theme.MUTED)).append(Theme.text(Money.dollars(don), Theme.VIOLET));
            }
            c.append(Theme.text("  ·  Danke fürs Mitbieten!", Theme.MUTED));
            return c;
        }
        if (auction.mode == Auction.Mode.BID) {
            c.append(Theme.text(bidders + " Bieter", Theme.MUTED));
            if (don > 0) {
                c.append(Theme.text("  ·  ♥ ", Theme.MUTED)).append(Theme.text(Money.dollars(don), Theme.VIOLET));
            }
            c.append(Theme.text("  ·  ", Theme.FAINT)).append(Theme.text("/pay " + me + " <Gebot>", Theme.TEXT));
        } else {
            c.append(Theme.text("/pay " + me + " " + Money.format(auction.buyNowPrice), Theme.TEXT));
        }
        return c;
    }
}
