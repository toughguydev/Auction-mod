package dev.auctionmod.client.ui;

import dev.auctionmod.client.AuctionController;
import dev.auctionmod.client.AuctionModClient;
import dev.auctionmod.client.Disguise;
import dev.auctionmod.client.ModConfig;
import dev.auctionmod.client.ui.Widgets.FlatButton;
import dev.auctionmod.client.ui.Widgets.Style;
import dev.auctionmod.client.ui.Widgets.Toggle;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.AuctionManager;
import dev.auctionmod.core.ChatParser;
import dev.auctionmod.core.Money;
import dev.auctionmod.core.Payment;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Das Menü der Mod: dunkles Fenster mit Seitenleiste, eigene Bedienelemente und Live-Vorschau der Tafel. */
public final class AuctionScreen extends Screen {
    private enum Tab {
        AUCTIONS("Auktionen", "◈"),
        NEW("Neue Auktion", "+"),
        DISGUISE("Blockoptik", "◧"),
        SETTINGS("Einstellungen", "⚙");

        final String label;
        final String icon;

        Tab(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private record Hit(int x1, int y1, int x2, int y2, Runnable action) {
        boolean contains(double x, double y) {
            return x >= x1 && x < x2 && y >= y1 && y < y2;
        }
    }

    private record Entry<T>(T value, String name, ItemStack icon) {
    }

    // Zustand, der beim Schließen erhalten bleibt
    private static Tab tab = null;
    private static Auction.Mode newMode = Auction.Mode.BID;
    private static String newItemId = null;
    private static String newCount = "1";
    private static String newDuration = null;
    private static String newMinBid = null;
    private static String newPrice = "";
    private static String newValue = "";
    private static boolean newAntiSnipe = true;
    private static String newSearch = "";
    /** Das echte Item aus der Hand (mit Verzauberungen) als JSON, nur solange dieses Item gewählt ist. */
    private static String newStackJson = null;
    private static String newStackName = null;
    private static ItemStack newStack = null;
    private static int selectedId = Integer.MIN_VALUE;

    private static final int UNASSIGNED = -1;
    /** Versionsnummer, damit man sieht, ob alle dieselbe Mod-Version haben. */
    private static final String MOD_VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("auctionmod")
        .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");

    private final List<Hit> hits = new ArrayList<>();
    private int wx, wy, ww, wh, cx, cy, cw, ch;
    private long openedAt;
    private float tabIndicator = -1;

    // Neue Auktion
    private final List<Entry<Item>> allItems = new ArrayList<>();
    private List<Entry<Item>> filteredItems = new ArrayList<>();
    private int gridScroll;
    private EditBox searchBox, countBox, durationBox, minBidBox, priceBox, valueBox;
    private String startError = "";
    private int recentCount;

    // Auktionen
    private int listScroll;
    private Payment selectedPayment;
    private int moveTargetIndex;

    // Blockoptik
    private final List<Entry<Block>> allBlocks = new ArrayList<>();
    private List<Entry<Block>> srcList = new ArrayList<>();
    private List<Entry<Block>> dstList = new ArrayList<>();
    private Block srcBlock, dstBlock;
    private int srcScroll, dstScroll, mapScroll;
    private EditBox srcBox, dstBox;

    // Einstellungen
    private EditBox testBox;
    private Component testResult = Component.empty();

    public AuctionScreen() {
        super(Component.literal("Auction Mod"));
    }

    /** Öffnet das Menü direkt auf einem Bereich (AUCTIONS, NEW, DISGUISE, SETTINGS). */
    public static void openOn(String tabName) {
        tab = Tab.valueOf(tabName);
        net.minecraft.client.Minecraft.getInstance().setScreen(new AuctionScreen());
    }

    /** Vorbelegung für "Neue Auktion", z. B. aus dem Testablauf. */
    public static void prefill(String itemId, String minBid, String duration) {
        newItemId = itemId;
        newMinBid = minBid;
        newDuration = duration;
    }

    private static AuctionController ctl() {
        return AuctionModClient.controller();
    }

    private static ModConfig cfg() {
        return AuctionModClient.config();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ Aufbau

    @Override
    protected void init() {
        if (openedAt == 0) {
            openedAt = System.currentTimeMillis();
        }
        if (tab == null) {
            tab = ctl().manager().running().isEmpty() ? Tab.NEW : Tab.AUCTIONS;
        }
        if (allItems.isEmpty()) {
            Disguise.bypass(() -> {
                for (Item item : BuiltInRegistries.ITEM) {
                    if (item != Items.AIR) {
                        ItemStack st = new ItemStack(item);
                        allItems.add(new Entry<>(item, st.getHoverName().getString(), st));
                    }
                }
                for (Block block : BuiltInRegistries.BLOCK) {
                    if (block != Blocks.AIR && block.asItem() != Items.AIR) {
                        allBlocks.add(new Entry<>(block, block.getName().getString(), new ItemStack(block.asItem())));
                    }
                }
                return null;
            });
        }

        ww = Math.min(480, width - 16);
        wh = Math.min(284, height - 16);
        wx = (width - ww) / 2;
        wy = (height - wh) / 2;
        cx = wx + 112;
        cy = wy + 14;
        cw = ww - 124;
        ch = wh - 28;

        // Seitenleiste
        int ty = wy + 46;
        for (Tab t : Tab.values()) {
            final Tab target = t;
            addRenderableWidget(new FlatButton(wx + 8, ty, 96, 20, Component.literal(t.icon + "  " + t.label), Style.SUBTLE, Theme.GOLD, () -> switchTab(target))
                .dynamicLabel(() -> Theme.text(target.icon + "  ", tab == target ? Theme.GOLD : Theme.FAINT)
                    .append(Theme.text(target.label, tab == target ? Theme.TEXT : Theme.MUTED))));
            ty += 24;
        }

        switch (tab) {
            case NEW -> initNew();
            case AUCTIONS -> initAuctions();
            case DISGUISE -> initDisguise();
            case SETTINGS -> initSettings();
        }
    }

    private void switchTab(Tab t) {
        if (tab != t) {
            storeNewFields();
            tab = t;
            rebuildWidgets();
        }
    }

    @Override
    public void onClose() {
        storeNewFields();
        cfg().save();
        ctl().saveNow();
        super.onClose();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (AuctionModClient.openMenu.matches(event) && !(getFocused() instanceof EditBox)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    // ------------------------------------------------------------------ Zeichnen

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        renderBlurredBackground(g);
        g.fill(0, 0, width, height, Theme.SCRIM);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        float open = Math.min(1f, (System.currentTimeMillis() - openedAt) / 180f);
        float ease = 1 - (1 - open) * (1 - open) * (1 - open);
        int slide = Math.round((1 - ease) * 10);

        g.pose().pushMatrix();
        g.pose().translate(0, slide);

        // Fenster
        Widgets.round(g, wx - 1, wy - 1, wx + ww + 1, wy + wh + 1, Theme.argb(0x000000, 0x60));
        Widgets.round(g, wx, wy, wx + ww, wy + wh, Theme.opaque(0x0E1116));
        g.fill(wx, wy, wx + 104 + 4, wy + wh, Theme.opaque(0x0B0D12));
        g.fill(wx + 108, wy + 8, wx + 109, wy + wh - 8, Theme.opaque(0x1B212B));
        // Akzentkante oben, mit Verlauf
        g.fillGradient(wx + 1, wy, wx + ww / 2, wy + 1, Theme.opaque(Theme.GOLD), Theme.opaque(Theme.GOLD));
        for (int i = 0; i < ww - 2; i++) {
            float t = (float) i / (ww - 2);
            int c = Theme.lerp(Theme.GOLD, Theme.CYAN_DEEP, t);
            g.fill(wx + 1 + i, wy, wx + 2 + i, wy + 1, Theme.argb(c, (int) (0xFF * (1 - t * 0.6f))));
        }

        // Logo
        g.drawString(font, Theme.gradient("◆ AUKTION", Theme.GOLD, Theme.GOLD_DEEP, true, 0), wx + 12, wy + 14, -1, false);
        g.drawString(font, Theme.text("Stream Edition", Theme.FAINT), wx + 12, wy + 26, -1, false);

        // Tab-Markierung gleitet
        int targetY = wy + 46 + tab.ordinal() * 24;
        tabIndicator = tabIndicator < 0 ? targetY : tabIndicator + (targetY - tabIndicator) * 0.3f;
        int iy = Math.round(tabIndicator);
        Widgets.round(g, wx + 8, iy, wx + 104, iy + 20, Theme.argb(Theme.GOLD, 0x14));
        g.fill(wx + 6, iy + 4, wx + 8, iy + 16, Theme.opaque(Theme.GOLD));

        // Fußzeile der Seitenleiste
        int running = ctl().manager().running().size();
        g.drawString(font, Theme.text("● ", running > 0 ? Theme.RED : Theme.FAINT).append(Theme.text(running + " live", Theme.MUTED)).append(Theme.text("   v" + MOD_VERSION, Theme.FAINT)), wx + 12, wy + wh - 30, -1, false);
        g.drawString(font, Theme.text("K Menü · J Fokus", Theme.FAINT), wx + 12, wy + wh - 18, -1, false);

        switch (tab) {
            case NEW -> renderNew(g, mx, my - slide);
            case AUCTIONS -> renderAuctions(g, mx, my - slide);
            case DISGUISE -> renderDisguise(g, mx, my - slide);
            case SETTINGS -> renderSettings(g, mx, my - slide);
        }

        super.render(g, mx, my - slide, pt);
        g.pose().popMatrix();
    }

    private void heading(GuiGraphics g, String title, String sub) {
        g.drawString(font, Theme.bold(title, Theme.TEXT), cx, cy, -1, false);
        if (sub != null) {
            g.drawString(font, Theme.text(sub, Theme.FAINT), cx + font.width(Theme.bold(title, 0)) + 8, cy, -1, false);
        }
    }

    private void label(GuiGraphics g, String s, int x, int y) {
        g.drawString(font, Theme.text(s, Theme.MUTED), x, y, -1, false);
    }

    // ------------------------------------------------------------------ Eingaben

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        float open = Math.min(1f, (System.currentTimeMillis() - openedAt) / 180f);
        int slide = Math.round((1 - (1 - (1 - open) * (1 - open) * (1 - open))) * 10);
        for (Hit h : new ArrayList<>(hits)) {
            if (h.contains(event.x(), event.y() - slide)) {
                h.action().run();
                return true;
            }
        }
        setFocused(null);
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        int d = sy > 0 ? -1 : 1;
        if (tab == Tab.NEW) {
            gridScroll = Math.max(0, gridScroll + d);
        } else if (tab == Tab.AUCTIONS) {
            listScroll = Math.max(0, listScroll + d);
        } else if (tab == Tab.DISGUISE) {
            int mid = cx + cw / 2;
            if (y > cy + 160) {
                mapScroll = Math.max(0, mapScroll + d);
            } else if (x < mid) {
                srcScroll = Math.max(0, srcScroll + d);
            } else {
                dstScroll = Math.max(0, dstScroll + d);
            }
        }
        return true;
    }

    // ================================================================== Neue Auktion

    private int formW() {
        return cw - 142;
    }

    private void initNew() {
        if (newDuration == null) {
            newDuration = cfg().defaultDuration;
        }
        if (newMinBid == null) {
            newMinBid = cfg().defaultMinBid;
        }
        int fw = formW();
        int y0 = cy + 18;

        int segX = cx + fw - 120;
        addRenderableWidget(new FlatButton(segX, cy - 4, 58, 16, Component.literal("Bieten"), Style.GHOST, Theme.GOLD, () -> {
            newMode = Auction.Mode.BID;
            storeNewFields();
            rebuildWidgets();
        })).setStyle(newMode == Auction.Mode.BID ? Style.PRIMARY : Style.GHOST, Theme.GOLD);
        addRenderableWidget(new FlatButton(segX + 62, cy - 4, 58, 16, Component.literal("Sofortkauf"), Style.GHOST, Theme.CYAN, () -> {
            newMode = Auction.Mode.BUY_NOW;
            storeNewFields();
            rebuildWidgets();
        })).setStyle(newMode == Auction.Mode.BUY_NOW ? Style.PRIMARY : Style.GHOST, Theme.CYAN);

        addRenderableWidget(new FlatButton(cx, y0 + 10, 72, 18, Component.literal("✋ In der Hand"), Style.GHOST, accentNew(), this::takeHeld));
        searchBox = addRenderableWidget(Widgets.field(font, cx + 78, y0 + 10, fw - 78, newSearch, "Item suchen…", 64));
        searchBox.setResponder(s -> {
            newSearch = s;
            gridScroll = 0;
            filterItems();
        });
        filterItems();

        int fy = y0 + 104;
        countBox = addRenderableWidget(Widgets.field(font, cx, fy, 40, newCount, "1", 4));
        countBox.setFilter(s -> s.matches("[0-9]*"));
        durationBox = addRenderableWidget(Widgets.field(font, cx + 46, fy, 58, newDuration, "60s, 5m", 10));
        if (newMode == Auction.Mode.BID) {
            minBidBox = addRenderableWidget(Widgets.field(font, cx + 110, fy, fw - 110, newMinBid, "optional, z. B. 3M", 16));
            priceBox = null;
        } else {
            priceBox = addRenderableWidget(Widgets.field(font, cx + 110, fy, fw - 110, newPrice, "z. B. 10M", 16));
            minBidBox = null;
        }

        // Schnellwahl: Dauer und Mindestgebot/Preis mit einem Klick
        int chipY = fy + 17;
        String[] durs = {"30s", "1m", "2m", "5m"};
        for (int i = 0; i < durs.length; i++) {
            final String d = durs[i];
            addRenderableWidget(new FlatButton(cx + i * 27, chipY, 24, 11, Component.literal(d), Style.SUBTLE, accentNew(), () -> durationBox.setValue(d)));
        }
        String[] mins = {"1M", "5M", "10M", "50M"};
        int mw = Math.max(20, (fw - 110 - 9) / 4);
        for (int i = 0; i < mins.length; i++) {
            final String v = mins[i];
            addRenderableWidget(new FlatButton(cx + 110 + i * (mw + 3), chipY, mw, 11, Component.literal(v), Style.SUBTLE, accentNew(), () -> {
                EditBox target = minBidBox != null ? minBidBox : priceBox;
                if (target != null) {
                    target.setValue(v);
                }
            }));
        }

        int fy2 = fy + 44;
        valueBox = addRenderableWidget(Widgets.field(font, cx, fy2, fw / 2 - 4, newValue, "optional", 16));
        if (newMode == Auction.Mode.BID) {
            addRenderableWidget(new Toggle(cx + fw / 2 + 6, fy2 + 2, fw / 2 - 6, Component.literal("Snipe-Schutz"), Theme.GOLD, () -> newAntiSnipe, v -> newAntiSnipe = v));
        }

        addRenderableWidget(new FlatButton(cx, fy2 + 26, fw, 20, Component.literal("Starten"), Style.PRIMARY, accentNew(), this::startAuction)
            .dynamicLabel(() -> Component.literal(newMode == Auction.Mode.BID ? "▶  Auktion starten" : "▶  Sofortkauf starten")));
    }

    private int accentNew() {
        return newMode == Auction.Mode.BUY_NOW ? Theme.CYAN : Theme.GOLD;
    }

    private void storeNewFields() {
        if (tab != Tab.NEW || countBox == null) {
            return;
        }
        newCount = countBox.getValue();
        newDuration = durationBox.getValue();
        if (minBidBox != null) {
            newMinBid = minBidBox.getValue();
        }
        if (priceBox != null) {
            newPrice = priceBox.getValue();
        }
        newValue = valueBox.getValue();
    }

    private void filterItems() {
        String q = newSearch.toLowerCase(Locale.ROOT).trim();
        filteredItems = new ArrayList<>();
        if (q.isEmpty()) {
            // Zuletzt versteigerte Items zuerst
            for (String id : cfg().recentItems) {
                for (Entry<Item> e : allItems) {
                    if (BuiltInRegistries.ITEM.getKey(e.value()).toString().equals(id)) {
                        filteredItems.add(e);
                        break;
                    }
                }
            }
        }
        recentCount = filteredItems.size();
        for (Entry<Item> e : allItems) {
            if (q.isEmpty() && filteredItems.subList(0, recentCount).contains(e)) {
                continue;
            }
            if (q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q) || BuiltInRegistries.ITEM.getKey(e.value()).getPath().contains(q.replace(' ', '_'))) {
                filteredItems.add(e);
            }
        }
    }

    private void takeHeld() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        ItemStack held = minecraft.player.getMainHandItem();
        if (held.isEmpty()) {
            startError = "Du hältst nichts in der Hand.";
            return;
        }
        selectItem(held.getItem());
        newStackJson = dev.auctionmod.client.ItemStacks.encode(held);
        newStackName = Disguise.bypass(() -> held.getHoverName().getString());
        newStack = held.copyWithCount(1);
        countBox.setValue(String.valueOf(held.getCount()));
    }

    private void selectItem(Item item) {
        newItemId = BuiltInRegistries.ITEM.getKey(item).toString();
        newStackJson = null;
        newStackName = null;
        newStack = null;
        startError = "";
        // Wert aus dem letzten /ah-Kauf vorschlagen
        String name = Disguise.realName(item).getString();
        long per = AuctionController.rememberedPrice(name);
        if (per > 0 && valueBox != null && valueBox.getValue().isBlank()) {
            int count = parseCount();
            valueBox.setValue(Money.format(per * count));
        }
    }

    private int parseCount() {
        try {
            return Math.max(1, Integer.parseInt(countBox.getValue().trim()));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private Item selectedItem() {
        if (newItemId == null) {
            return null;
        }
        Identifier id = Identifier.tryParse(newItemId);
        return id == null ? null : BuiltInRegistries.ITEM.getValue(id);
    }

    private void startAuction() {
        storeNewFields();
        Item item = selectedItem();
        if (item == null || item == Items.AIR) {
            startError = "Wähle zuerst ein Item.";
            return;
        }
        long dur = Theme.parseDuration(newDuration);
        long now = System.currentTimeMillis();
        int count = parseCount();
        String name = newStackName != null ? newStackName : Disguise.realName(item).getString();
        Auction a;
        if (newMode == Auction.Mode.BID) {
            if (dur < 5_000) {
                startError = "Dauer: mindestens 5s (z. B. 60s, 5m, 1h).";
                return;
            }
            long min = newMinBid == null || newMinBid.isBlank() ? 0 : Money.parse(newMinBid).orElse(-1);
            if (min < 0) {
                startError = "Mindestgebot nicht lesbar (z. B. 3M, 500K).";
                return;
            }
            a = Auction.bid(0, newItemId, name, count, min, dur, now);
            a.antiSnipe = cfg().antiSnipe.copy();
            a.antiSnipe.enabled = newAntiSnipe;
        } else {
            long price = Money.parse(newPrice).orElse(0);
            if (price <= 0) {
                startError = "Preis fehlt (z. B. 10M).";
                return;
            }
            if (!newDuration.isBlank() && dur == 0) {
                startError = "Dauer nicht lesbar (leer = ohne Zeitlimit).";
                return;
            }
            a = Auction.buyNow(0, newItemId, name, count, price, dur, now);
        }
        a.itemValue = Money.parse(newValue).orElse(0);
        a.stackJson = newStackJson;
        ctl().start(a);
        selectedId = a.id;
        startError = "";
        tab = Tab.AUCTIONS;
        rebuildWidgets();
    }

    private void renderNew(GuiGraphics g, int mx, int my) {
        int fw = formW();
        int y0 = cy + 18;
        int acc = accentNew();
        heading(g, "Neue Auktion", null);

        label(g, "ITEM", cx, y0);
        Widgets.frame(g, font, searchBox, null, acc);

        // Raster
        int gy = y0 + 34;
        int cols = Math.max(1, fw / 18);
        int rows = 3;
        int maxScroll = Math.max(0, (filteredItems.size() + cols - 1) / cols - rows);
        gridScroll = Math.min(gridScroll, maxScroll);
        Widgets.round(g, cx - 1, gy - 1, cx + cols * 18 + 1, gy + rows * 18 + 1, Theme.opaque(0x0B0D12));
        Item hovered = null;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int idx = (gridScroll + r) * cols + c;
                if (idx >= filteredItems.size()) {
                    continue;
                }
                Entry<Item> e = filteredItems.get(idx);
                int x = cx + c * 18, y = gy + r * 18;
                boolean sel = newItemId != null && newItemId.equals(BuiltInRegistries.ITEM.getKey(e.value()).toString());
                boolean hov = mx >= x && mx < x + 18 && my >= y && my < y + 18;
                if (sel) {
                    Widgets.round(g, x, y, x + 18, y + 18, Theme.argb(acc, 0x50));
                    Widgets.outline(g, x, y, x + 18, y + 18, Theme.opaque(acc));
                } else if (hov) {
                    Widgets.round(g, x, y, x + 18, y + 18, Theme.argb(0xFFFFFF, 0x18));
                }
                if (idx < recentCount && newSearch.isBlank()) {
                    g.fill(x + 1, y + 16, x + 17, y + 17, Theme.argb(acc, 0x90));
                }
                Disguise.bypass(() -> {
                    g.renderItem(e.icon(), x + 1, y + 1);
                    return null;
                });
                if (hov) {
                    hovered = e.value();
                }
                final Item it = e.value();
                hits.add(new Hit(x, y, x + 18, y + 18, () -> selectItem(it)));
            }
        }
        if (maxScroll > 0) {
            int trackH = rows * 18;
            int barH = Math.max(6, trackH * rows / (rows + maxScroll));
            int barY = gy + (trackH - barH) * gridScroll / maxScroll;
            g.fill(cx + cols * 18 + 3, gy, cx + cols * 18 + 4, gy + trackH, Theme.opaque(0x1B212B));
            g.fill(cx + cols * 18 + 3, barY, cx + cols * 18 + 4, barY + barH, Theme.opaque(Theme.MUTED));
        }
        if (filteredItems.isEmpty()) {
            g.drawString(font, Theme.text("Nichts gefunden", Theme.FAINT), cx + 6, gy + 22, -1, false);
        }

        Item sel = selectedItem();

        Widgets.frame(g, font, countBox, "ANZAHL", acc);
        Widgets.frame(g, font, durationBox, "DAUER", acc);
        if (minBidBox != null) {
            Widgets.frame(g, font, minBidBox, "MINDESTGEBOT", acc);
        }
        if (priceBox != null) {
            Widgets.frame(g, font, priceBox, "PREIS", acc);
        }
        Widgets.frame(g, font, valueBox, "ITEMWERT (GEWINN/VERLUST)", acc);

        if (!startError.isEmpty()) {
            g.drawString(font, Theme.text("⚠ " + startError, Theme.RED), cx, cy + ch - 6, -1, false);
        } else {
            String hint = newMode == Auction.Mode.BID
                ? "Jede Zahlung zählt als Gebot. Unter Minimum = Spende."
                : "Wer zuerst den Preis zahlt, bekommt das Item.";
            g.drawString(font, Theme.text(hint, Theme.FAINT), cx, cy + ch - 6, -1, false);
        }

        drawPreview(g, cx + fw + 12, cy - 4, 130, ch + 4, sel);

        if (hovered != null) {
            final Item hv = hovered;
            Disguise.bypass(() -> {
                g.setTooltipForNextFrame(font, Disguise.realName(hv), mx, my);
                return null;
            });
        }
    }

    /** Kleine Nachbildung der Tafel, damit man vor dem Start sieht, wie es aussieht. */
    private void drawPreview(GuiGraphics g, int x, int y, int w, int h, Item item) {
        // Die Vorschau zeigt das gewählte Farbschema der Tafel
        Theme.Palette pal = Theme.palette();
        int acc = newMode == Auction.Mode.BUY_NOW ? pal.buy : pal.bid;
        int deep = newMode == Auction.Mode.BUY_NOW ? pal.buyDeep : pal.bidDeep;
        long t = System.currentTimeMillis();

        label(g, "VORSCHAU", x, y);
        int py = y + 12;
        int ph = 160;
        Widgets.round(g, x, py, x + w, py + ph, Theme.opaque(0x0B0D12));
        Widgets.round(g, x + 6, py + 6, x + w - 6, py + ph - 6, Theme.panel());
        g.fill(x + 7, py + 6, x + w - 7, py + 7, Theme.opaque(acc));

        int mid = x + w / 2;
        String label = newMode == Auction.Mode.BUY_NOW ? "SOFORTKAUF" : "LIVE AUKTION";
        float shine = (t % 2000) / 2000f;
        Component head = Theme.text((t / 500) % 2 == 0 ? "● " : "○ ", Theme.RED).append(Theme.gradient(label, acc, deep, true, shine));
        small(g, head, mid, py + 12, 0.7f);

        String name = item == null ? "Item wählen" : newStackName != null ? newStackName : Disguise.realName(item).getString();
        int count = countBox == null ? 1 : parseCount();
        int nameColor = item == null ? Theme.FAINT : newStack != null ? dev.auctionmod.client.ItemStacks.rarityColor(newStack, Theme.TEXT) : Theme.TEXT;
        small(g, Theme.bold((count > 1 ? count + "× " : "") + name, nameColor), mid, py + 22, 0.85f);

        // Item schwebt über der Tafel
        if (item != null) {
            float bob = (float) Math.sin(t / 300.0) * 2f;
            g.pose().pushMatrix();
            g.pose().translate(mid - 12, py + 34 + bob);
            g.pose().scale(1.5f, 1.5f);
            Disguise.bypass(() -> {
                g.renderItem(newStack != null ? newStack : new ItemStack(item), 0, 0);
                return null;
            });
            g.pose().popMatrix();
        }

        String amount;
        if (newMode == Auction.Mode.BUY_NOW) {
            long p = priceBox == null ? 0 : Money.parse(priceBox.getValue()).orElse(0);
            amount = "$" + Money.format(p);
        } else {
            long m = minBidBox == null ? 0 : Money.parse(minBidBox.getValue()).orElse(0);
            amount = "$" + Money.format(m);
        }
        small(g, Theme.bold(amount, acc), mid, py + 64, 2.2f);

        small(g, Theme.text(newMode == Auction.Mode.BUY_NOW ? "Zahle den Preis und es gehört dir" : "Noch keine Gebote", Theme.MUTED), mid, py + 88, 0.7f);

        // Balken
        int bx1 = x + 16, bx2 = x + w - 16, by = py + 100;
        g.fill(bx1, by, bx2, by + 2, Theme.opaque(Theme.FAINT));
        float prog = (t % 6000) / 6000f;
        int filled = Math.round((bx2 - bx1) * (1 - prog));
        int end = prog < 0.5f ? Theme.lerp(acc, deep, prog * 2) : Theme.lerp(deep, Theme.RED, (prog - 0.5f) * 2);
        for (int i = 0; i < filled; i++) {
            g.fill(bx1 + i, by, bx1 + i + 1, by + 2, Theme.opaque(Theme.lerp(acc, end, filled <= 1 ? 1 : (float) i / (filled - 1))));
        }

        String dur = durationBox == null ? "" : durationBox.getValue();
        long ms = Theme.parseDuration(dur);
        String timeTxt = ms > 0 ? Theme.time(ms) : (newMode == Auction.Mode.BUY_NOW ? "∞" : "—");
        small(g, Theme.text("⌚ ", Theme.MUTED).append(Theme.bold(timeTxt, Theme.TEXT)), mid, by + 7, 0.75f);

        int[] colors = {Theme.GOLD, 0xC9D1E0, 0xD39465};
        for (int i = 0; i < 3; i++) {
            small(g, Theme.bold((i + 1) + "  ", colors[i]).append(Theme.text("—", Theme.FAINT)), mid, by + 18 + i * 8, 0.7f);
        }

        String me = minecraft != null ? minecraft.getUser().getName() : "du";
        small(g, Theme.text("/pay " + me + (newMode == Auction.Mode.BUY_NOW ? " " + amount.substring(1) : " <Gebot>"), Theme.MUTED), mid, by + 46, 0.65f);
        g.drawString(font, Theme.text("So sieht die Tafel aus.", Theme.FAINT), x, py + ph + 6, -1, false);
    }

    /** Zentrierter, skalierter Text. */
    private void small(GuiGraphics g, Component c, int centerX, int y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(centerX, y);
        g.pose().scale(scale, scale);
        g.drawString(font, c, -font.width(c) / 2, 0, -1, true);
        g.pose().popMatrix();
    }

    // ================================================================== Auktionen

    private List<Integer> entries() {
        List<Integer> ids = new ArrayList<>();
        AuctionManager m = ctl().manager();
        // Laufende zuerst, dann beendete (neueste oben)
        for (int i = m.auctions.size() - 1; i >= 0; i--) {
            if (m.auctions.get(i).isRunning()) {
                ids.add(m.auctions.get(i).id);
            }
        }
        if (!m.unassigned.isEmpty()) {
            ids.add(UNASSIGNED);
        }
        for (int i = m.auctions.size() - 1; i >= 0; i--) {
            if (!m.auctions.get(i).isRunning()) {
                ids.add(m.auctions.get(i).id);
            }
        }
        return ids;
    }

    private void initAuctions() {
        List<Integer> ids = entries();
        if (selectedId == Integer.MIN_VALUE || !ids.contains(selectedId)) {
            selectedId = ids.isEmpty() ? Integer.MIN_VALUE : ids.get(0);
        }
        int dx = cx + 160;
        int dw = cw - 160;
        AuctionManager m = ctl().manager();

        if (selectedId == UNASSIGNED) {
            addMoveButtons(dx, dw, null);
            return;
        }
        Auction a = m.get(selectedId);
        if (a == null) {
            return;
        }
        int by = cy + 102;
        int bw = (dw - 6) / 2;
        if (a.isRunning()) {
            addRenderableWidget(new FlatButton(dx, by, bw, 18, Component.literal("◎ Fokus"), Style.GHOST, Theme.accent(a), () -> {
                m.focusedId = a.id;
                ctl().markDirty();
            }).dynamicLabel(() -> Theme.text(m.focusedId == a.id ? "◉ Im Fokus" : "◎ Fokus setzen", m.focusedId == a.id ? Theme.accent(a) : Theme.TEXT)));
            addRenderableWidget(new FlatButton(dx + bw + 6, by, bw, 18, Component.literal("⌖ Tafel hierher"), Style.GHOST, Theme.accent(a), () -> ctl().moveHere(a)));
            addRenderableWidget(new FlatButton(dx, by + 21, bw, 18, Component.literal("✔ Jetzt beenden"), Style.GHOST, Theme.MINT, () -> {
                ctl().endNow(a);
                rebuildWidgets();
            }));
            addRenderableWidget(new FlatButton(dx + bw + 6, by + 21, bw, 18, Component.literal("✖ Abbrechen"), Style.DANGER, Theme.RED, () -> {
                ctl().cancel(a);
                rebuildWidgets();
            }));
        } else {
            addRenderableWidget(new FlatButton(dx, by, bw, 18, Component.literal("⌖ Tafel hierher"), Style.GHOST, Theme.accent(a), () -> ctl().moveHere(a)));
            addRenderableWidget(new FlatButton(dx + bw + 6, by, bw, 18, Component.literal("🗑 Entfernen"), Style.DANGER, Theme.RED, () -> {
                ctl().remove(a);
                selectedId = Integer.MIN_VALUE;
                rebuildWidgets();
            }).dynamicLabel(() -> Component.literal("✖ Entfernen")));
        }
        addMoveButtons(dx, dw, a);
    }

    private List<Auction> moveTargets(Auction from) {
        List<Auction> list = new ArrayList<>();
        for (Auction o : ctl().manager().running()) {
            if (o != from) {
                list.add(o);
            }
        }
        return list;
    }

    private void addMoveButtons(int dx, int dw, Auction from) {
        int y = cy + ch - 18;
        addRenderableWidget(new FlatButton(dx, y, dw - 76, 18, Component.empty(), Style.GHOST, Theme.GOLD, () -> {
            List<Auction> t = moveTargets(from);
            if (!t.isEmpty()) {
                moveTargetIndex = (moveTargetIndex + 1) % t.size();
            }
        }).dynamicLabel(() -> {
            List<Auction> t = moveTargets(from);
            if (t.isEmpty()) {
                return Theme.text("Kein anderes Ziel", Theme.FAINT);
            }
            Auction target = t.get(Math.min(moveTargetIndex, t.size() - 1));
            return Theme.text("Ziel ▸ ", Theme.MUTED).append(Theme.bold("#" + target.id + " " + target.itemName, Theme.accent(target)));
        }));
        addRenderableWidget(new FlatButton(dx + dw - 72, y, 72, 18, Component.literal("Verschieben"), Style.PRIMARY, Theme.GOLD, () -> {
            List<Auction> t = moveTargets(from);
            if (selectedPayment == null || t.isEmpty()) {
                return;
            }
            Auction target = t.get(Math.min(moveTargetIndex, t.size() - 1));
            if (ctl().manager().reassign(selectedPayment, from, target)) {
                ctl().markDirty();
                selectedPayment = null;
                rebuildWidgets();
            }
        }));
    }

    private void renderAuctions(GuiGraphics g, int mx, int my) {
        AuctionManager m = ctl().manager();
        long now = System.currentTimeMillis();
        heading(g, "Auktionen", m.running().size() + " laufend · " + m.auctions.size() + " gesamt");

        List<Integer> ids = entries();
        int ly = cy + 18;
        int lw = 150;
        int rowH = 28;
        int visible = Math.max(1, (ch - 18) / rowH);
        listScroll = Math.min(listScroll, Math.max(0, ids.size() - visible));

        if (ids.isEmpty()) {
            Widgets.round(g, cx, ly, cx + cw, ly + 60, Theme.opaque(0x141922));
            g.drawString(font, Theme.bold("Noch keine Auktionen", Theme.TEXT), cx + 12, ly + 14, -1, false);
            g.drawString(font, Theme.text("Starte eine unter \"Neue Auktion\".", Theme.MUTED), cx + 12, ly + 28, -1, false);
            hits.add(new Hit(cx, ly, cx + cw, ly + 60, () -> switchTab(Tab.NEW)));
            return;
        }

        for (int i = 0; i < visible && i + listScroll < ids.size(); i++) {
            int id = ids.get(i + listScroll);
            int y = ly + i * rowH;
            boolean sel = id == selectedId;
            boolean hov = mx >= cx && mx < cx + lw && my >= y && my < y + rowH - 3;
            Widgets.round(g, cx, y, cx + lw, y + rowH - 3, Theme.opaque(sel ? 0x1D2430 : hov ? 0x181E28 : 0x141922));
            if (id == UNASSIGNED) {
                g.fill(cx, y + 3, cx + 2, y + rowH - 6, Theme.opaque(Theme.GOLD));
                g.drawString(font, Theme.bold("⚠ Nicht zugeordnet", Theme.GOLD), cx + 8, y + 4, -1, false);
                g.drawString(font, Theme.text(m.unassigned.size() + " Zahlungen", Theme.MUTED), cx + 8, y + 14, -1, false);
            } else {
                Auction a = m.get(id);
                if (a == null) {
                    continue;
                }
                int stripe = a.isRunning() ? Theme.accent(a) : a.state == Auction.State.ENDED ? Theme.MINT : Theme.RED;
                g.fill(cx, y + 3, cx + 2, y + rowH - 6, Theme.opaque(stripe));
                Item item = BuiltInRegistries.ITEM.getValue(Identifier.tryParse(a.itemId));
                if (item != null) {
                    g.renderItem(new ItemStack(item), cx + 6, y + 4);
                }
                String name = a.itemName;
                if (font.width(name) > lw - 70) {
                    name = font.plainSubstrByWidth(name, lw - 74) + "…";
                }
                g.drawString(font, Theme.text(name, Theme.TEXT), cx + 26, y + 4, -1, false);
                long amt = a.mode == Auction.Mode.BUY_NOW ? a.buyNowPrice : a.state == Auction.State.ENDED ? a.winningTotal : a.topBid();
                g.drawString(font, Theme.bold("$" + Money.format(amt), Theme.accent(a)), cx + 26, y + 14, -1, false);
                chip(g, a, cx + lw - 4, y + 4, now);
                if (a.id == m.focusedId && a.isRunning()) {
                    g.drawString(font, Theme.text("◉", Theme.accent(a)), cx + lw - 10, y + 14, -1, false);
                }
            }
            hits.add(new Hit(cx, y, cx + lw, y + rowH - 3, () -> {
                selectedId = id;
                selectedPayment = null;
                moveTargetIndex = 0;
                rebuildWidgets();
            }));
        }

        int dx = cx + 160;
        int dw = cw - 160;
        if (selectedId == UNASSIGNED) {
            g.drawString(font, Theme.bold("Nicht zugeordnete Zahlungen", Theme.GOLD), dx, ly, -1, false);
            g.drawString(font, Theme.text("Kamen, als keine Auktion lief.", Theme.MUTED), dx, ly + 11, -1, false);
            paymentList(g, mx, my, m.unassigned, dx, ly + 26, dw, ch - 50);
            return;
        }
        Auction a = m.get(selectedId);
        if (a == null) {
            return;
        }
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.tryParse(a.itemId));
        if (item != null) {
            g.renderItem(new ItemStack(item), dx, ly);
        }
        g.drawString(font, Theme.bold("#" + a.id + "  " + a.itemName, Theme.TEXT), dx + 20, ly, -1, false);
        String mode = a.mode == Auction.Mode.BUY_NOW ? "Sofortkauf" : "Auktion";
        g.drawString(font, Theme.text(mode + (a.count > 1 ? " · " + a.count + " Stück" : ""), Theme.MUTED), dx + 20, ly + 10, -1, false);

        // Kennzahlen in zwei Spalten
        int sy = ly + 26;
        int col2 = dx + dw / 2;
        if (a.mode == Auction.Mode.BID) {
            stat(g, "TOP-GEBOT", Money.dollars(a.state == Auction.State.ENDED ? a.winningTotal : a.topBid()), Theme.accent(a), dx, sy);
            var lead = a.leader();
            stat(g, a.state == Auction.State.ENDED ? "GEWINNER" : "FÜHRT", a.state == Auction.State.ENDED ? (a.winner == null ? "—" : a.winner) : lead == null ? "—" : lead.player(), Theme.TEXT, col2, sy);
        } else {
            stat(g, "PREIS", Money.dollars(a.buyNowPrice), Theme.accent(a), dx, sy);
            stat(g, "KÄUFER", a.winner == null ? "—" : a.winner, Theme.TEXT, col2, sy);
        }
        stat(g, "ERLÖS", Money.dollars(a.totalReceived()), Theme.TEXT, dx, sy + 24);
        if (a.isRunning()) {
            stat(g, "RESTZEIT", Theme.time(a.remaining(now)), a.remaining(now) <= 10_000 ? Theme.RED : Theme.TEXT, col2, sy + 24);
        } else if (a.itemValue > 0) {
            long p = a.profit();
            stat(g, p >= 0 ? "GEWINN" : "VERLUST", (p >= 0 ? "+" : "") + Money.dollars(p), p >= 0 ? Theme.MINT : Theme.RED, col2, sy + 24);
        } else {
            stat(g, "STATUS", a.state == Auction.State.ENDED ? "Beendet" : "Abgebrochen", Theme.MUTED, col2, sy + 24);
        }
        if (a.mode == Auction.Mode.BID) {
            String extra = a.bidderCount() + " Bieter";
            if (a.donations() > 0) {
                extra += " · ♥ " + Money.dollars(a.donations());
            }
            if (a.bigExtensions + a.smallExtensions > 0) {
                extra += " · ⚡" + (a.bigExtensions + a.smallExtensions);
            }
            g.drawString(font, Theme.text(extra, Theme.FAINT), dx, sy + 48, -1, false);
        }

        // Zahlungen
        int py = cy + 156;
        g.drawString(font, Theme.text("ZAHLUNGEN", Theme.MUTED), dx, py - 10, -1, false);
        paymentList(g, mx, my, a.payments, dx, py, dw, cy + ch - 22 - py);
    }

    private void chip(GuiGraphics g, Auction a, int rightX, int y, long now) {
        String s;
        int c;
        if (a.isRunning()) {
            s = Theme.time(a.remaining(now));
            c = a.remaining(now) <= 10_000 ? Theme.RED : Theme.accent(a);
        } else if (a.state == Auction.State.ENDED) {
            s = "FERTIG";
            c = Theme.MINT;
        } else {
            s = "ABGEBR.";
            c = Theme.RED;
        }
        int w = font.width(s) + 6;
        Widgets.round(g, rightX - w, y - 1, rightX, y + 9, Theme.argb(c, 0x30));
        g.drawString(font, Theme.text(s, c), rightX - w + 3, y, -1, false);
    }

    private void stat(GuiGraphics g, String label, String value, int color, int x, int y) {
        g.drawString(font, Theme.text(label, Theme.FAINT), x, y, -1, false);
        g.drawString(font, Theme.bold(value, color), x, y + 10, -1, false);
    }

    private void paymentList(GuiGraphics g, int mx, int my, List<Payment> list, int x, int y, int w, int h) {
        int rowH = 12;
        int rows = Math.max(1, h / rowH);
        Widgets.round(g, x, y, x + w, y + rows * rowH + 2, Theme.opaque(0x0B0D12));
        if (list.isEmpty()) {
            g.drawString(font, Theme.text("Noch keine Zahlungen", Theme.FAINT), x + 4, y + 3, -1, false);
            return;
        }
        int start = Math.max(0, list.size() - rows);
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        for (int i = 0; i < rows && start + i < list.size(); i++) {
            Payment p = list.get(list.size() - 1 - i);
            int ry = y + 1 + i * rowH;
            boolean sel = p == selectedPayment;
            boolean hov = mx >= x && mx < x + w && my >= ry && my < ry + rowH;
            if (sel || hov) {
                g.fill(x + 1, ry, x + w - 1, ry + rowH, Theme.argb(sel ? Theme.GOLD : 0xFFFFFF, sel ? 0x30 : 0x12));
            }
            String time = java.time.LocalTime.ofInstant(java.time.Instant.ofEpochMilli(p.time), java.time.ZoneId.systemDefault()).format(fmt);
            g.drawString(font, Theme.text(time, Theme.FAINT), x + 4, ry + 2, -1, false);
            g.drawString(font, Theme.text(p.player, Theme.TEXT), x + 50, ry + 2, -1, false);
            String amt = Money.dollars(p.amount);
            g.drawString(font, Theme.bold(amt, Theme.GOLD), x + w - 4 - font.width(Theme.bold(amt, 0)), ry + 2, -1, false);
            hits.add(new Hit(x, ry, x + w, ry + rowH, () -> selectedPayment = sel ? null : p));
        }
    }

    // ================================================================== Blockoptik

    private void initDisguise() {
        addRenderableWidget(new Toggle(cx, cy + 16, cw, Component.literal("Blockoptik aktiv"), Theme.VIOLET,
            () -> cfg().disguiseEnabled, v -> {
                cfg().disguiseEnabled = v;
                cfg().save();
                Disguise.apply();
            }));
        int half = (cw - 8) / 2;
        srcBox = addRenderableWidget(Widgets.field(font, cx, cy + 56, half, "", "Echter Block…", 48));
        dstBox = addRenderableWidget(Widgets.field(font, cx + half + 8, cy + 56, half, "", "Sieht aus wie…", 48));
        srcBox.setResponder(s -> {
            srcScroll = 0;
            srcList = filterBlocks(s);
        });
        dstBox.setResponder(s -> {
            dstScroll = 0;
            dstList = filterBlocks(s);
        });
        srcList = filterBlocks("");
        dstList = filterBlocks("");
        addRenderableWidget(new FlatButton(cx, cy + 150, cw, 18, Component.literal("Hinzufügen"), Style.PRIMARY, Theme.VIOLET, this::addDisguise)
            .dynamicLabel(() -> {
                if (srcBlock == null || dstBlock == null) {
                    return Component.literal("Links und rechts je einen Block wählen");
                }
                return Component.literal(Disguise.realName(srcBlock).getString() + "  →  " + Disguise.realName(dstBlock).getString());
            }));
    }

    private List<Entry<Block>> filterBlocks(String query) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        List<Entry<Block>> out = new ArrayList<>();
        for (Entry<Block> e : allBlocks) {
            if (q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q) || BuiltInRegistries.BLOCK.getKey(e.value()).getPath().contains(q.replace(' ', '_'))) {
                out.add(e);
            }
        }
        return out;
    }

    private void addDisguise() {
        if (srcBlock == null || dstBlock == null || srcBlock == dstBlock) {
            return;
        }
        String from = BuiltInRegistries.BLOCK.getKey(srcBlock).toString();
        String to = BuiltInRegistries.BLOCK.getKey(dstBlock).toString();
        Map<String, String> map = cfg().disguises;
        // Keine Ketten: Ziel darf selbst nicht verkleidet sein, und was schon Ziel ist, nicht verkleiden
        if (map.containsKey(to) || map.containsValue(from)) {
            return;
        }
        map.put(from, to);
        cfg().disguiseEnabled = true;
        cfg().save();
        Disguise.apply();
        srcBlock = null;
        dstBlock = null;
    }

    private void renderDisguise(GuiGraphics g, int mx, int my) {
        heading(g, "Blockoptik", "nur in deinem Client");
        int half = (cw - 8) / 2;
        g.drawString(font, Theme.text("Andere Spieler sehen weiter die echten Blöcke.", Theme.FAINT), cx, cy + 34, -1, false);

        Widgets.frame(g, font, srcBox, "ECHTER BLOCK", Theme.VIOLET);
        Widgets.frame(g, font, dstBox, "SIEHT AUS WIE", Theme.VIOLET);

        srcScroll = blockList(g, mx, my, srcList, cx, cy + 76, half, srcScroll, srcBlock, b -> srcBlock = b);
        dstScroll = blockList(g, mx, my, dstList, cx + half + 8, cy + 76, half, dstScroll, dstBlock, b -> dstBlock = b);

        // Bestehende Zuordnungen
        int y = cy + 174;
        g.drawString(font, Theme.text("AKTIV (" + cfg().disguises.size() + ")", Theme.MUTED), cx, y, -1, false);
        List<Map.Entry<String, String>> list = new ArrayList<>(cfg().disguises.entrySet());
        int rows = Math.max(1, (cy + ch - (y + 12)) / 16);
        mapScroll = Math.min(mapScroll, Math.max(0, list.size() - rows));
        if (list.isEmpty()) {
            g.drawString(font, Theme.text("Noch keine Blockoptik angelegt.", Theme.FAINT), cx, y + 14, -1, false);
        }
        for (int i = 0; i < rows && i + mapScroll < list.size(); i++) {
            Map.Entry<String, String> e = list.get(i + mapScroll);
            int ry = y + 12 + i * 16;
            Block from = BuiltInRegistries.BLOCK.getValue(Identifier.tryParse(e.getKey()));
            Block to = BuiltInRegistries.BLOCK.getValue(Identifier.tryParse(e.getValue()));
            Widgets.round(g, cx, ry, cx + cw, ry + 15, Theme.opaque(0x141922));
            Disguise.bypass(() -> {
                g.renderItem(new ItemStack(from.asItem()), cx + 2, ry);
                g.renderItem(new ItemStack(to.asItem()), cx + 130, ry);
                return null;
            });
            g.drawString(font, Theme.text(Disguise.realName(from).getString(), Theme.TEXT), cx + 20, ry + 4, -1, false);
            g.drawString(font, Theme.text("→", Theme.VIOLET), cx + 118, ry + 4, -1, false);
            g.drawString(font, Theme.text(Disguise.realName(to).getString(), Theme.TEXT), cx + 148, ry + 4, -1, false);
            boolean hov = mx >= cx + cw - 16 && mx < cx + cw && my >= ry && my < ry + 15;
            g.drawString(font, Theme.text("✖", hov ? Theme.RED : Theme.FAINT), cx + cw - 12, ry + 4, -1, false);
            final String key = e.getKey();
            hits.add(new Hit(cx + cw - 16, ry, cx + cw, ry + 15, () -> {
                cfg().disguises.remove(key);
                cfg().save();
                Disguise.apply();
            }));
        }
    }

    private int blockList(GuiGraphics g, int mx, int my, List<Entry<Block>> list, int x, int y, int w, int scroll, Block selected, java.util.function.Consumer<Block> pick) {
        int rows = 4;
        int rowH = 16;
        scroll = Math.min(scroll, Math.max(0, list.size() - rows));
        Widgets.round(g, x, y, x + w, y + rows * rowH + 2, Theme.opaque(0x0B0D12));
        for (int i = 0; i < rows && i + scroll < list.size(); i++) {
            Entry<Block> e = list.get(i + scroll);
            int ry = y + 1 + i * rowH;
            boolean sel = e.value() == selected;
            boolean hov = mx >= x && mx < x + w && my >= ry && my < ry + rowH;
            if (sel || hov) {
                g.fill(x + 1, ry, x + w - 1, ry + rowH, Theme.argb(sel ? Theme.VIOLET : 0xFFFFFF, sel ? 0x40 : 0x12));
            }
            Disguise.bypass(() -> {
                g.renderItem(e.icon(), x + 2, ry);
                return null;
            });
            String name = e.name();
            if (font.width(name) > w - 24) {
                name = font.plainSubstrByWidth(name, w - 28) + "…";
            }
            g.drawString(font, Theme.text(name, sel ? Theme.TEXT : 0xC4CAD6), x + 20, ry + 4, -1, false);
            hits.add(new Hit(x, ry, x + w, ry + rowH, () -> pick.accept(e.value())));
        }
        return scroll;
    }

    // ================================================================== Einstellungen

    private void initSettings() {
        ModConfig c = cfg();
        int colW = (cw - 12) / 2;
        int y = cy + 20;
        addRenderableWidget(new Toggle(cx, y, colW, Component.literal("Töne"), Theme.GOLD, () -> c.sounds, v -> c.sounds = v));
        addRenderableWidget(new Toggle(cx, y + 18, colW, Component.literal("Partikel"), Theme.GOLD, () -> c.particles, v -> c.particles = v));
        addRenderableWidget(new Toggle(cx, y + 36, colW, Component.literal("HUD-Übersicht"), Theme.GOLD, () -> c.hud, v -> c.hud = v));
        addRenderableWidget(new Toggle(cx, y + 54, colW, Component.literal("HUD rechts"), Theme.GOLD, () -> c.hudRight, v -> c.hudRight = v));

        int x2 = cx + colW + 12;
        EditBox dur = addRenderableWidget(Widgets.field(font, x2, y + 10, colW / 2 - 3, c.defaultDuration, "60s", 10));
        dur.setResponder(s -> c.defaultDuration = s);
        EditBox dist = addRenderableWidget(Widgets.field(font, x2 + colW / 2 + 3, y + 10, colW / 2 - 3, String.valueOf(c.panelDistance), "3.2", 5));
        dist.setResponder(s -> {
            try {
                c.panelDistance = Math.max(1.5, Math.min(8, Double.parseDouble(s)));
            } catch (NumberFormatException ignored) {
                // Eingabe noch unvollständig
            }
        });
        EditBox size = addRenderableWidget(Widgets.field(font, x2 + colW / 2 + 3, y + 44, colW / 2 - 3, String.valueOf(c.panelScale), "1.0", 4));
        size.setResponder(s -> {
            try {
                double v = Double.parseDouble(s);
                if (v >= 0.6 && v <= 1.6 && v != c.panelScale) {
                    c.panelScale = v;
                    ctl().stages().rebuildAll();
                }
            } catch (NumberFormatException ignored) {
                // Eingabe noch unvollständig
            }
        });
        EditBox height = addRenderableWidget(Widgets.field(font, x2, y + 84, colW / 2 - 3, String.valueOf(c.panelHeight), "0.0", 5));
        height.setResponder(s -> {
            try {
                c.panelHeight = Math.max(-2, Math.min(2, Double.parseDouble(s)));
            } catch (NumberFormatException ignored) {
                // Eingabe noch unvollständig
            }
        });
        addRenderableWidget(new FlatButton(cx, y + 84, colW / 2 - 3, 14, Component.empty(), Style.GHOST, Theme.GOLD, () -> {
            c.theme = Theme.palette().next().name();
            Theme.setPalette(c.theme);
            ctl().stages().rebuildAll();
        }).dynamicLabel(() -> Component.literal("Farbe: " + Theme.palette().label)));
        addRenderableWidget(new FlatButton(cx + colW / 2 + 3, y + 84, colW / 2 - 3, 14, Component.empty(), Style.GHOST, Theme.GOLD, () -> {
            c.panelSide = switch (c.panelSide.toUpperCase(Locale.ROOT)) {
                case "LEFT" -> "CENTER";
                case "CENTER" -> "RIGHT";
                default -> "LEFT";
            };
        }).dynamicLabel(() -> Component.literal("Seite: " + switch (c.panelSide.toUpperCase(Locale.ROOT)) {
            case "LEFT" -> "Links";
            case "CENTER" -> "Mitte";
            default -> "Rechts";
        })));
        EditBox keep = addRenderableWidget(Widgets.field(font, x2, y + 44, colW / 2 - 3, String.valueOf(c.keepEndedSeconds), "45", 4));
        keep.setFilter(s -> s.matches("[0-9]*"));
        keep.setResponder(s -> c.keepEndedSeconds = s.isEmpty() ? 0 : Integer.parseInt(s));

        // Snipe-Schutz
        int sy = y + 130;
        int fw = (cw - 4 * 6) / 5;
        String[] values = {
            String.valueOf(c.antiSnipe.windowSeconds), String.valueOf(c.antiSnipe.bigThresholdPercent),
            String.valueOf(c.antiSnipe.bigExtendSeconds), String.valueOf(c.antiSnipe.smallExtendSeconds),
            String.valueOf(c.antiSnipe.maxBigExtensions)
        };
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            EditBox b = addRenderableWidget(Widgets.field(font, cx + i * (fw + 6), sy, fw, values[i], "", 3));
            b.setFilter(s -> s.matches("[0-9]*"));
            b.setResponder(s -> {
                int v = s.isEmpty() ? 0 : Integer.parseInt(s);
                switch (idx) {
                    case 0 -> c.antiSnipe.windowSeconds = v;
                    case 1 -> c.antiSnipe.bigThresholdPercent = v;
                    case 2 -> c.antiSnipe.bigExtendSeconds = v;
                    case 3 -> c.antiSnipe.smallExtendSeconds = v;
                    default -> c.antiSnipe.maxBigExtensions = v;
                }
            });
        }

        testBox = addRenderableWidget(Widgets.field(font, cx, sy + 40, cw, "", "Chat-Zeile einfügen, z. B. Mathios7 paid you $5M", 256));
        testBox.setResponder(this::testLine);
    }

    private void testLine(String s) {
        if (s.isBlank()) {
            testResult = Component.empty();
            return;
        }
        ChatParser p = ctl().parser();
        var pay = p.parsePayment(s, 0);
        if (pay.isPresent()) {
            testResult = Theme.text("✔ Zahlung erkannt: ", Theme.MINT).append(Theme.bold(pay.get().player + " · " + Money.dollars(pay.get().amount), Theme.TEXT));
            return;
        }
        var buy = p.parsePurchase(s);
        if (buy.isPresent()) {
            testResult = Theme.text("✔ Einkauf erkannt: ", Theme.MINT).append(Theme.bold(buy.get().count() + "× " + buy.get().item() + " · " + Money.dollars(buy.get().amount()), Theme.TEXT));
            return;
        }
        testResult = Theme.text("✖ Nicht erkannt. Eigenes Muster in config/auctionmod/config.json eintragen.", Theme.RED);
    }

    private void renderSettings(GuiGraphics g, int mx, int my) {
        heading(g, "Einstellungen", "werden automatisch gespeichert");
        int colW = (cw - 12) / 2;
        int x2 = cx + colW + 12;
        int y = cy + 20;
        for (var child : children()) {
            if (child instanceof EditBox b) {
                Widgets.frame(g, font, b, null, Theme.GOLD);
            }
        }
        label(g, "DAUER", x2, y);
        label(g, "ABSTAND", x2 + colW / 2 + 3, y);
        label(g, "NACH ENDE s", x2, y + 34);
        label(g, "GRÖSSE", x2 + colW / 2 + 3, y + 34);
        label(g, "HÖHE", x2, y + 74);
        label(g, "TAFEL", cx, y + 74);

        int sy = y + 130;
        int fw = (cw - 4 * 6) / 5;
        g.drawString(font, Theme.bold("Snipe-Schutz", Theme.TEXT), cx, sy - 26, -1, false);
        String[] labels = {"FENSTER s", "GROSS AB %", "GROSS +s", "KLEIN +s", "MAX GROSS"};
        for (int i = 0; i < 5; i++) {
            label(g, labels[i], cx + i * (fw + 6), sy - 14);
        }
        g.drawString(font, Theme.bold("Chat-Erkennung testen", Theme.TEXT), cx, sy + 24, -1, false);
        g.drawString(font, testResult, cx, sy + 62, -1, false);
        g.drawString(font, Theme.text(cfg().paymentPatterns.size() + " Zahlungsmuster aktiv (Donut, EssentialsX, Deutsch)", Theme.FAINT), cx, sy + 74, -1, false);
    }
}
