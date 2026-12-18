package dev.auctionmod.client.ui;

import dev.auctionmod.client.AuctionModClient;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.AuctionManager;
import dev.auctionmod.core.Money;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Kompakte Übersicht aller laufenden Auktionen am Bildschirmrand. */
public final class AuctionHud {
    private static final int CARD_W = 168;
    private static final int CARD_H = 30;
    private static final int GAP = 4;

    /** Animationszustand pro Auktion: wann die Karte erschien, letzte gesehene Zahlung. */
    private static final class Anim {
        long shownAt;
        int payments;
        long payAt;
        String payText = "";
        ItemStack icon;
    }

    private static final java.util.Map<Integer, Anim> ANIM = new java.util.HashMap<>();

    private AuctionHud() {
    }

    private static Anim anim(Auction a, long now) {
        Anim an = ANIM.get(a.id);
        if (an == null) {
            an = new Anim();
            an.shownAt = now;
            an.payments = a.payments.size();
            an.icon = dev.auctionmod.client.ItemStacks.of(a);
            ANIM.put(a.id, an);
        }
        if (a.payments.size() > an.payments) {
            var p = a.payments.get(a.payments.size() - 1);
            an.payAt = now;
            an.payText = "+$" + Money.format(p.amount) + " " + p.player;
        }
        an.payments = a.payments.size();
        return an;
    }

    private static float easeOut(float t) {
        t = Math.max(0, Math.min(1, t));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!AuctionModClient.config().hud || mc.options.hideGui || mc.player == null || mc.getDebugOverlay().showDebugScreen()) {
            return;
        }
        AuctionManager m = AuctionModClient.controller().manager();
        long now = System.currentTimeMillis();
        long keep = 8_000;
        List<Auction> shown = new ArrayList<>();
        for (Auction a : m.auctions) {
            if (a.isRunning() || (a.state == Auction.State.ENDED && now - a.endedAt < keep)) {
                shown.add(a);
            }
        }
        if (shown.isEmpty() && m.unassigned.isEmpty()) {
            return;
        }

        Font font = mc.font;
        boolean right = AuctionModClient.config().hudRight;
        int x = right ? g.guiWidth() - CARD_W - 6 : 6;
        int y = 6;

        int max = Math.min(shown.size(), 5);
        java.util.Set<Integer> alive = new java.util.HashSet<>();
        for (int i = 0; i < max; i++) {
            Auction a = shown.get(i);
            alive.add(a.id);
            Anim an = anim(a, now);
            // Karte gleitet vom Rand herein
            float in = easeOut((now - an.shownAt) / 320f);
            int off = Math.round((1 - in) * (CARD_W + 12)) * (right ? 1 : -1);
            drawCard(g, font, a, x + off, y, a.id == m.focusedId && a.isRunning(), now, an);
            y += CARD_H + GAP;
        }
        ANIM.keySet().retainAll(alive);
        if (shown.size() > max) {
            g.drawString(font, "+" + (shown.size() - max) + " weitere", x + 4, y, Theme.opaque(Theme.MUTED), true);
            y += 12;
        }
        if (!m.unassigned.isEmpty()) {
            String s = "⚠ " + m.unassigned.size() + " Zahlung" + (m.unassigned.size() == 1 ? "" : "en") + " nicht zugeordnet";
            int w = font.width(s) + 10;
            g.fill(x, y, x + w, y + 14, Theme.PANEL_SOFT);
            g.fill(x, y, x + 2, y + 14, Theme.opaque(Theme.GOLD));
            g.drawString(font, s, x + 6, y + 3, Theme.opaque(Theme.GOLD), false);
        }
    }

    private static void drawCard(GuiGraphics g, Font font, Auction a, int x, int y, boolean focused, long now, Anim an) {
        int acc = Theme.accent(a);
        boolean last = a.isRunning() && a.hasTimeLimit() && a.remaining(now) <= 10_000;
        int stripe = last ? Theme.RED : a.state == Auction.State.ENDED ? Theme.MINT : acc;

        g.fill(x, y, x + CARD_W, y + CARD_H, focused ? Theme.argb(0x161B24, 0xE8) : Theme.PANEL_SOFT);
        g.fill(x, y, x + (focused ? 3 : 2), y + CARD_H, Theme.opaque(stripe));
        if (focused) {
            // feine Kante oben und unten
            g.fill(x, y, x + CARD_W, y + 1, Theme.argb(stripe, 0x70));
        }

        // Aufblitzen bei einer neuen Zahlung
        long since = now - an.payAt;
        if (an.payAt > 0 && since < 600) {
            int alpha = (int) (0x60 * (1 - since / 600f));
            g.fill(x, y, x + CARD_W, y + CARD_H, Theme.argb(acc, alpha));
        }
        g.renderItem(an.icon, x + 7, y + 7);

        int tx = x + 28;
        String name = a.itemName;
        int maxName = CARD_W - 28 - 46;
        if (font.width(name) > maxName) {
            name = font.plainSubstrByWidth(name, maxName - font.width("…")) + "…";
        }
        g.drawString(font, name, tx, y + 5, Theme.opaque(Theme.TEXT), false);

        String time = a.isRunning() ? Theme.time(a.remaining(now)) : "✔";
        int timeColor = last ? Theme.RED : a.isRunning() ? Theme.MUTED : Theme.MINT;
        g.drawString(font, time, x + CARD_W - 6 - font.width(time), y + 5, Theme.opaque(timeColor), false);

        String amount;
        String who;
        if (a.mode == Auction.Mode.BUY_NOW) {
            amount = "$" + Money.format(a.buyNowPrice);
            who = a.winner != null ? "♛ " + a.winner : "Sofortkauf";
        } else {
            long top = a.state == Auction.State.ENDED ? a.winningTotal : a.topBid();
            amount = "$" + Money.format(top);
            var lead = a.leader();
            who = a.state == Auction.State.ENDED ? (a.winner == null ? "keine Gebote" : "♛ " + a.winner) : lead == null ? "keine Gebote" : "♛ " + lead.player();
        }
        g.drawString(font, amount, tx, y + 17, Theme.opaque(last ? Theme.RED : acc), true);
        int ax = tx + font.width(amount) + 6;
        String w = who;
        int maxWho = x + CARD_W - 6 - ax;
        if (font.width(w) > maxWho) {
            w = font.plainSubstrByWidth(w, Math.max(0, maxWho - font.width("…"))) + "…";
        }
        int whoColor = Theme.MUTED;
        if (an.payAt > 0 && since < 2_500 && a.isRunning()) {
            // Mini-Ticker: letzte Zahlung kurz statt des Namens
            w = an.payText;
            if (font.width(w) > maxWho) {
                w = font.plainSubstrByWidth(w, Math.max(0, maxWho - font.width("…"))) + "…";
            }
            float fade = since < 2_000 ? 1f : 1 - (since - 2_000) / 500f;
            whoColor = Theme.lerp(Theme.MUTED, Theme.MINT, fade);
        }
        g.drawString(font, w, ax, y + 17, Theme.opaque(whoColor), false);

        // Zeitlinie unten
        if (a.isRunning() && a.hasTimeLimit()) {
            int full = CARD_W - 3;
            int filled = (int) Math.round(full * (1 - a.progress(now)));
            g.fill(x + 3, y + CARD_H - 1, x + CARD_W, y + CARD_H, Theme.argb(Theme.FAINT, 0x90));
            g.fill(x + 3, y + CARD_H - 1, x + 3 + filled, y + CARD_H, Theme.opaque(last ? Theme.RED : acc));
        }
    }
}
