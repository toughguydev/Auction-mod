package dev.auctionmod.client;

import dev.auctionmod.client.ui.AuctionScreen;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.Payment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.phys.Vec3;

/**
 * Automatischer Testablauf mit Screenshots. Läuft nur in der Entwicklungsumgebung und nur mit
 * der Umgebungsvariable AUCTIONMOD_AUTOTEST=1. In der fertigen Mod passiert hier nichts.
 */
final class DevAutopilot {
    private int t = -1;
    private int joinedTicks;

    static void install() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment() || !"1".equals(System.getenv("AUCTIONMOD_AUTOTEST"))) {
            return;
        }
        DevAutopilot p = new DevAutopilot();
        ClientTickEvents.END_CLIENT_TICK.register(p::tick);
        AuctionModClient.LOG.info("Testablauf aktiv");
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (t < 0) {
            // Erst ein paar Sekunden warten, bis Chunks geladen sind
            if (++joinedTicks < 100) {
                return;
            }
            t = 0;
        }
        var ctl = AuctionModClient.controller();
        long now = System.currentTimeMillis();
        switch (t) {
            case 0 -> {
                AuctionModClient.config().disguises.clear();
                AuctionModClient.config().disguiseEnabled = false;
                Disguise.apply();
                mc.options.hideGui = false;
                mc.player.setXRot(4f);
                mc.player.setYRot(0f);
                Auction a = Auction.bid(0, "minecraft:gilded_blackstone", "Gilded Blackstone", 1, 3_000_000, 30_000, now);
                a.itemValue = 8_100_000;
                a.antiSnipe = AuctionModClient.config().antiSnipe.copy();
                ctl.start(a);
            }
            case 30 -> shot(mc, "01_start");
            case 40 -> pay("Mathios7", 5_000_000);
            case 43 -> shot(mc, "02_bid_pulse");
            case 80 -> pay("Bob_Builder", 6_500_000);
            case 84 -> shot(mc, "03_overtake");
            case 90 -> pay("Kid123", 250_000);
            case 100 -> pay("Luna", 7_000_000);
            case 120 -> shot(mc, "03b_hype_ranks");
            case 130 -> AuctionScreen.openOn("AUCTIONS");
            case 150 -> shot(mc, "04_menu_auctions");
            case 155 -> {
                AuctionScreen.prefill("minecraft:netherite_ingot", "5M", "2m");
                AuctionScreen.openOn("NEW");
            }
            case 175 -> shot(mc, "05_menu_new");
            case 180 -> AuctionScreen.openOn("DISGUISE");
            case 200 -> shot(mc, "06_menu_disguise");
            case 205 -> AuctionScreen.openOn("SETTINGS");
            case 225 -> shot(mc, "07_menu_settings");
            case 230 -> mc.setScreen(null);
            case 430 -> shot(mc, "08_final_seconds");
            case 520 -> pay("Mathios7", 3_000_000);
            case 524 -> shot(mc, "09_snipe");
            case 540 -> {
                Auction b = Auction.buyNow(0, "minecraft:netherite_ingot", "Netherite Ingot", 2, 10_000_000, 0, now);
                ctl.start(b);
            }
            case 545 -> {
                Vec3 back = mc.player.position().add(0, 0, -4.5);
                mc.player.setPos(back.x, back.y, back.z);
            }
            case 570 -> shot(mc, "10_two_auctions");
            case 600 -> pay("Steve", 10_000_000);
            case 606 -> shot(mc, "11_buynow_sold");
            case 615 -> {
                // Verzaubertes Schwert in die Hand (nur lokal) und per Schnell-Auktion starten
                var reg = mc.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
                var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_SWORD);
                sword.enchant(reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 5);
                sword.enchant(reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING), 3);
                sword.enchant(reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);
                sword.enchant(reg.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING), 1);
                mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), sword);
                ctl.quickStart();
                mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), net.minecraft.world.item.ItemStack.EMPTY);
            }
            case 625 -> pay("Mathios7", 2_000_000);
            case 635 -> shot(mc, "11b_enchanted_quick");
            case 640 -> {
                AuctionModClient.config().disguises.put("minecraft:grass_block", "minecraft:diamond_block");
                AuctionModClient.config().disguiseEnabled = true;
                Disguise.apply();
                mc.player.setXRot(55f);
            }
            case 700 -> shot(mc, "12_disguise");
            case 705 -> {
                AuctionModClient.config().disguises.clear();
                AuctionModClient.config().disguiseEnabled = false;
                AuctionModClient.config().save();
                Disguise.apply();
                mc.player.setXRot(4f);
            }
            default -> {
            }
        }
        // Ende der ersten Auktion abwarten, dann Siegerbild und Schluss
        Auction first = ctl.manager().get(1);
        if (t > 705 && first != null && first.state == Auction.State.ENDED && endShotAt < 0) {
            endShotAt = t + 12;
        }
        if (first != null && first.isRunning() && first.remaining(now) <= 3_400 && first.remaining(now) > 2_600 && !countdownShot) {
            countdownShot = true;
            shot(mc, "12b_countdown");
        }
        if (t == endShotAt) {
            shot(mc, "13_ended");
        }
        if (endShotAt > 0 && t == endShotAt + 40) {
            shot(mc, "14_after");
            AuctionModClient.config().theme = "NEON";
            dev.auctionmod.client.ui.Theme.setPalette("NEON");
            ctl.stages().rebuildAll();
        }
        if (endShotAt > 0 && t == endShotAt + 70) {
            shot(mc, "15_neon");
            AuctionModClient.config().theme = "GOLD";
            dev.auctionmod.client.ui.Theme.setPalette("GOLD");
            AuctionModClient.config().save();
            ctl.saveNow();
            mc.stop();
        }
        if (t > 2400) {
            mc.stop();
        }
        t++;
    }

    private int endShotAt = -1;
    private boolean countdownShot;

    private static void pay(String who, long amount) {
        AuctionModClient.controller().handlePayment(new Payment(who, amount, System.currentTimeMillis(), "dev"), System.currentTimeMillis());
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1, msg -> AuctionModClient.LOG.info("Screenshot {}", name));
    }
}
