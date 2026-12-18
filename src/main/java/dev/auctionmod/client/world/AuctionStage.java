package dev.auctionmod.client.world;

import com.mojang.math.Transformation;
import dev.auctionmod.client.ui.Theme;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.Money;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Die Tafel einer Auktion in der Welt: eine dunkle Platte mit Akzentkante, darauf Status, Itemname, großer Betrag,
 * Führender, Zeitbalken, Top 3 und Fußzeile. Links daneben schwebt das Item mit Glow über einem Sockel.
 *
 * <p>Alles besteht aus Display-Entities, die nur in diesem Client existieren (negative IDs, nie an den Server
 * geschickt). Andere Spieler sehen davon nichts.
 */
public final class AuctionStage {
    private static int nextId = -1_000_000;

    // Maße der Tafel in Blöcken
    private static final float WIDTH = 2.25f;
    private static final float HEIGHT = 1.82f;
    private static final float TOP = 0.95f;
    private static final float PANEL_OFFSET = 0.45f;
    private static final float ITEM_OFFSET = 1.35f;

    private final Auction auction;
    private final ClientLevel level;
    private final List<Display> entities = new ArrayList<>();

    private final Display.TextDisplay plate;
    private final Display.TextDisplay accent;
    private final Display.TextDisplay header;
    private final Display.TextDisplay title;
    private final Display.TextDisplay amount;
    private final Display.TextDisplay leader;
    private final Display.TextDisplay bar;
    private final Display.TextDisplay info;
    private final Display.TextDisplay ranks;
    private final Display.TextDisplay footer;
    private final Display.ItemDisplay item;
    private final Display.BlockDisplay pedestal;

    private int age;
    private double shownAmount;
    private long lastTarget;
    private float pulse;
    private float spin;
    private int flashTicks;
    private Component flash;
    private int despawn = -1;
    private boolean introDone;
    private boolean flatItem;

    public AuctionStage(Auction auction, ClientLevel level) {
        this.auction = auction;
        this.level = level;
        this.shownAmount = targetAmount();
        this.lastTarget = targetAmount();

        plate = text(0);
        accent = text(0);
        header = text(0);
        title = text(0);
        amount = text(0);
        leader = text(0);
        bar = text(0);
        info = text(0);
        ranks = text(0);
        footer = text(0);

        item = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
        setup(item);
        ItemStack st = stack();
        // Blöcke drehen sich, flache Items (Barren, Schwerter) schauen zur Kamera, sonst wären sie zeitweise nur ein Strich
        flatItem = !(st.getItem() instanceof net.minecraft.world.item.BlockItem);
        if (flatItem) {
            item.setBillboardConstraints(Display.BillboardConstraints.VERTICAL);
        }
        item.setItemTransform(ItemDisplayContext.FIXED);
        item.setItemStack(st);
        item.setSharedFlag(6, true);

        pedestal = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
        setup(pedestal);
        pedestal.setBlockState(Blocks.POLISHED_BLACKSTONE.defaultBlockState());

        layout();
        for (Display d : entities) {
            level.addEntity(d);
        }
        // Statischen Inhalt sofort setzen, damit nichts leer aufblitzt
        refreshText(System.currentTimeMillis());
    }

    public Auction auction() {
        return auction;
    }

    public ClientLevel level() {
        return level;
    }

    // ------------------------------------------------------------------ Aufbau

    private Display.TextDisplay text(int background) {
        Display.TextDisplay d = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        setup(d);
        d.setLineWidth(2000);
        d.setBackgroundColor(background);
        d.setFlags((byte) 1); // Schatten
        return d;
    }

    private void setup(Display d) {
        d.setId(nextId--);
        d.setBillboardConstraints(d instanceof Display.TextDisplay ? Display.BillboardConstraints.VERTICAL : Display.BillboardConstraints.FIXED);
        d.setBrightnessOverride(new Brightness(15, 15));
        d.setViewRange(2.0f);
        d.setTransformationInterpolationDuration(1);
        entities.add(d);
    }

    private ItemStack stack() {
        Item it = BuiltInRegistries.ITEM.getValue(Identifier.tryParse(auction.itemId));
        ItemStack s = new ItemStack(it == null ? net.minecraft.world.item.Items.BARRIER : it);
        s.setCount(Math.max(1, Math.min(99, auction.count)));
        return s;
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
        Vec3 col = anchor.add(right().scale(PANEL_OFFSET));
        double top = auction.y + TOP;

        // Platte minimal hinter den Texten, damit sich nichts überlagert
        Vec3 back = col.add(forward().scale(0.03));
        plate.setPos(back.x, top - HEIGHT, back.z);
        Vec3 back2 = col.add(forward().scale(0.02));
        accent.setPos(back2.x, top - 0.035, back2.z);

        place(header, col, top - 0.075, 0.40f, 1);
        place(title, col, top - 0.20, 0.52f, 1);
        place(amount, col, top - 0.36, 1.55f, 1);
        place(leader, col, top - 0.79, 0.58f, 1);
        place(bar, col, top - 0.975, 0.50f, 1);
        place(info, col, top - 1.115, 0.45f, 1);
        place(ranks, col, top - 1.27, 0.42f, 3);
        place(footer, col, top - 1.655, 0.36f, 1);

        Vec3 itemPos = anchor.subtract(right().scale(ITEM_OFFSET));
        item.setPos(itemPos.x, top - 0.72, itemPos.z);
        pedestal.setPos(itemPos.x, top - 1.42, itemPos.z);
    }

    private void place(Display.TextDisplay d, Vec3 col, double topY, float scale, int lines) {
        d.setPos(col.x, topY - lines * 0.25 * scale, col.z);
    }

    // ------------------------------------------------------------------ Ereignisse

    public void onBid(Auction.Result result) {
        pulse = 1f;
        spin += 40f;
        if (result.extended()) {
            int secs = result.bigExtension() ? auction.antiSnipe.bigExtendSeconds : auction.antiSnipe.smallExtendSeconds;
            flash(Theme.bold("⚡ SNIPE-SCHUTZ · NOCH " + secs + "s", Theme.VIOLET), 60);
        } else if (result.outcome() == Auction.Outcome.DONATION) {
            flash(Theme.bold("♥ SPENDE · DANKE!", Theme.VIOLET), 50);
        }
        burst(result.outcome() == Auction.Outcome.DONATION ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ELECTRIC_SPARK, 14, 0.35);
    }

    public void onEnded() {
        pulse = 1.4f;
        if (auction.winner != null) {
            burst(ParticleTypes.TOTEM_OF_UNDYING, 60, 0.6);
            burst(ParticleTypes.FIREWORK, 30, 0.3);
        }
    }

    public void flash(Component text, int ticks) {
        flash = text;
        flashTicks = ticks;
    }

    private void burst(SimpleParticleType type, int count, double speed) {
        if (!dev.auctionmod.client.AuctionModClient.config().particles) {
            return;
        }
        Vec3 p = item.position();
        var rnd = level.getRandom();
        for (int i = 0; i < count; i++) {
            double vx = (rnd.nextDouble() - 0.5) * speed;
            double vy = rnd.nextDouble() * speed * 0.8;
            double vz = (rnd.nextDouble() - 0.5) * speed;
            level.addParticle(type, p.x, p.y + 0.4, p.z, vx, vy, vz);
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
        for (Display d : entities) {
            if (level.getEntity(d.getId()) != null) {
                level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
            }
        }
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

        long target = targetAmount();
        if (target != lastTarget) {
            lastTarget = target;
        }
        // Zahl läuft weich zum neuen Betrag hoch
        double diff = target - shownAmount;
        shownAmount = Math.abs(diff) < Math.max(1, target * 0.002) ? target : shownAmount + diff * 0.22;

        pulse = Math.max(0, pulse - 0.07f);

        refreshText(now);
        animate(now);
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

    private float intro() {
        float t = Math.min(1f, age / 12f);
        // easeOutBack: kurz über das Ziel hinaus, dann einrasten
        float c1 = 1.70158f;
        float c3 = c1 + 1;
        float v = 1 + c3 * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2);
        if (despawn >= 0) {
            v *= despawn / 10f;
        }
        return Math.max(0.001f, v);
    }

    private boolean finalSeconds(long now) {
        return auction.isRunning() && auction.hasTimeLimit() && auction.remaining(now) <= 10_000;
    }

    private void animate(long now) {
        float k = intro();
        boolean animating = age <= 14 || despawn >= 0 || pulse > 0 || finalSeconds(now) || !introDone;
        if (age > 14) {
            introDone = true;
        }

        if (animating) {
            Font font = Minecraft.getInstance().font;
            int spaceW = Math.max(1, font.width(" "));
            // Platte: Leerzeichen bestimmen die Breite, Zeilen die Höhe
            float plateScale = HEIGHT / (8 * 0.25f);
            scale(plate, plateScale * k, 1f);
            scale(accent, 0.14f * k, 1f);
            scale(header, 0.40f * k, 1f);
            scale(title, 0.52f * k, 1f);
            float beat = finalSeconds(now) ? (float) Math.max(0, Math.sin((now % 1000) / 1000.0 * Math.PI)) * 0.06f : 0f;
            scale(amount, 1.55f * k * (1 + 0.22f * easeOut(pulse) + beat), 1f);
            scale(leader, 0.58f * k, 1f);
            scale(bar, 0.50f * k, 1f);
            scale(info, 0.45f * k, 1f);
            scale(ranks, 0.42f * k, 1f);
            scale(footer, 0.36f * k, 1f);

            String plateLine = " ".repeat(Math.max(1, Math.round(WIDTH / (0.025f * plateScale) / spaceW)));
            setText(plate, Component.literal((plateLine + "\n").repeat(7) + plateLine));
            String accentLine = " ".repeat(Math.max(1, Math.round(WIDTH / (0.025f * 0.14f) / spaceW)));
            setText(accent, Component.literal(accentLine));
        }

        // Item: dreht sich, schwebt, pulsiert bei Geboten
        float speed = auction.isRunning() ? 3.0f : 7.0f;
        spin = (spin + speed + pulse * 10f) % 360f;
        float bob = (float) Math.sin(age * 0.09) * 0.06f;
        float s = 0.95f * k * (1 + 0.30f * easeOut(pulse));
        Quaternionf rot = flatItem
            ? new Quaternionf().rotationY((float) Math.toRadians(Math.sin(age * 0.05) * 18 + pulse * 25))
            : new Quaternionf().rotationY((float) Math.toRadians(spin));
        transform(item, new Vector3f(0, bob, 0), rot, new Vector3f(s, s, s));

        float ps = 0.62f * k;
        transform(pedestal, new Vector3f(-ps / 2, 0, -ps / 2), new Quaternionf(), new Vector3f(ps, 0.10f * k, ps));

        int glow = Theme.accent(auction);
        if (finalSeconds(now)) {
            glow = (now / 250) % 2 == 0 ? Theme.RED : Theme.accent(auction);
        } else if (pulse > 0.3f) {
            glow = Theme.MINT;
        } else if (auction.state == Auction.State.ENDED) {
            glow = Theme.MINT;
        }
        item.setGlowColorOverride(glow);
        accent.setBackgroundColor(Theme.opaque(finalSeconds(now) ? Theme.RED : Theme.accent(auction)));
    }

    private static float easeOut(float t) {
        t = Math.max(0, Math.min(1, t));
        return 1 - (1 - t) * (1 - t);
    }

    private void scale(Display d, float s, float unused) {
        transform(d, new Vector3f(), new Quaternionf(), new Vector3f(s, s, s));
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

        plate.setBackgroundColor(Theme.PANEL);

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
        setText(title, Theme.bold(count + auction.itemName, Theme.TEXT));

        // Großer Betrag
        long shown = Math.round(shownAmount);
        int amountColor = pulse > 0.25f ? Theme.lerp(acc, Theme.MINT, pulse) : last ? Theme.lerp(Theme.RED, Theme.TEXT, 0.15f) : acc;
        if (auction.state == Auction.State.ENDED) {
            amountColor = Theme.MINT;
        }
        if (auction.mode == Auction.Mode.BID && auction.state == Auction.State.RUNNING && auction.topBid() == 0) {
            long start = auction.minBid > 0 ? auction.minBid : 0;
            setText(amount, start > 0 ? Theme.bold("$" + Money.format(start), Theme.FAINT) : Theme.bold("$0", Theme.FAINT));
        } else {
            setText(amount, Theme.bold("$" + Money.format(shown), amountColor));
        }

        setText(leader, leaderLine());

        // Zeitbalken
        double fill = auction.hasTimeLimit() ? 1 - auction.progress(now) : 1;
        if (!auction.isRunning()) {
            fill = auction.state == Auction.State.ENDED ? 1 : 0;
        }
        int barColor = !auction.isRunning() ? (auction.state == Auction.State.ENDED ? Theme.MINT : Theme.RED) : last ? Theme.RED : acc;
        Font font = Minecraft.getInstance().font;
        int dashW = Math.max(1, font.width("▬"));
        int dashes = Math.max(8, Math.round((WIDTH - 0.22f) / (0.025f * 0.50f) / dashW));
        setText(bar, Theme.bar(fill, dashes, barColor, Theme.FAINT));

        setText(info, infoLine(now, last));
        setText(ranks, rankLines());
        setText(footer, footerLine());
    }

    private Component leaderLine() {
        if (auction.mode == Auction.Mode.BUY_NOW) {
            if (auction.state == Auction.State.ENDED && auction.winner != null) {
                return Theme.text("♛ Gekauft von ", Theme.MUTED).append(Theme.bold(auction.winner, Theme.MINT));
            }
            return Theme.text("Wer zuerst zahlt, gewinnt", Theme.MUTED);
        }
        var lead = auction.leader();
        if (auction.state == Auction.State.ENDED) {
            return auction.winner == null
                ? Theme.text("Keine Gebote", Theme.MUTED)
                : Theme.text("♛ Gewinner ", Theme.MUTED).append(Theme.bold(auction.winner, Theme.MINT));
        }
        if (lead == null) {
            return Theme.text("Noch keine Gebote", Theme.MUTED);
        }
        return Theme.text("♛ ", Theme.accent(auction)).append(Theme.bold(lead.player(), Theme.TEXT));
    }

    private Component infoLine(long now, boolean last) {
        MutableComponent c = Component.empty();
        if (auction.isRunning()) {
            c.append(Theme.text("⌚ ", last ? Theme.RED : Theme.MUTED))
                .append(Theme.bold(Theme.time(auction.remaining(now)), last ? Theme.RED : Theme.TEXT));
            if (auction.mode == Auction.Mode.BID && auction.minBid > 0) {
                c.append(Theme.text("    MIN ", Theme.MUTED)).append(Theme.bold(Money.dollars(auction.minBid), Theme.TEXT));
            }
            if (auction.mode == Auction.Mode.BID && auction.bigExtensions + auction.smallExtensions > 0) {
                c.append(Theme.text("    ⚡" + (auction.bigExtensions + auction.smallExtensions), Theme.VIOLET));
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

    private Component rankLines() {
        var list = auction.standings();
        int[] colors = {Theme.GOLD, 0xC9D1E0, 0xD39465};
        MutableComponent c = Component.empty();
        for (int i = 0; i < 3; i++) {
            if (i > 0) {
                c.append("\n");
            }
            if (i < list.size()) {
                var s = list.get(i);
                c.append(Theme.bold((i + 1) + "  ", colors[i]))
                    .append(Theme.text(s.player(), i == 0 ? Theme.TEXT : 0xC4CAD6))
                    .append(Theme.text("   " + Money.dollars(s.total()), i == 0 ? colors[0] : Theme.MUTED));
            } else {
                c.append(Theme.text((i + 1) + "  —", Theme.FAINT));
            }
        }
        return c;
    }

    private Component footerLine() {
        MutableComponent c = Component.empty();
        String me = Minecraft.getInstance().getUser().getName();
        if (!auction.isRunning()) {
            int bidders = auction.bidderCount();
            c.append(Theme.text(bidders + " Bieter", Theme.MUTED));
            long don = auction.donations();
            if (don > 0) {
                c.append(Theme.text("  ·  ♥ ", Theme.MUTED)).append(Theme.text(Money.dollars(don), Theme.VIOLET));
            }
            c.append(Theme.text("  ·  Danke fürs Mitbieten!", Theme.MUTED));
            return c;
        }
        if (auction.mode == Auction.Mode.BID) {
            int bidders = auction.bidderCount();
            c.append(Theme.text(bidders + " Bieter", Theme.MUTED));
            long don = auction.donations();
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
