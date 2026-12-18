package dev.auctionmod.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.auctionmod.client.ui.AuctionHud;
import dev.auctionmod.client.ui.AuctionScreen;
import dev.auctionmod.client.ui.Theme;
import dev.auctionmod.core.Auction;
import dev.auctionmod.core.Money;
import dev.auctionmod.core.Payment;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AuctionModClient implements ClientModInitializer {
    public static final String MOD_ID = "auctionmod";
    public static final Logger LOG = LoggerFactory.getLogger("AuctionMod");

    private static ModConfig config;
    private static AuctionController controller;

    public static KeyMapping openMenu;
    public static KeyMapping cycleFocus;
    public static KeyMapping toggleDisguise;
    public static KeyMapping quickAuction;

    public static ModConfig config() {
        return config;
    }

    public static AuctionController controller() {
        return controller;
    }

    @Override
    public void onInitializeClient() {
        config = ModConfig.load();
        Theme.setPalette(config.theme);
        controller = new AuctionController(AuctionStore.load());
        Disguise.reload();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        openMenu = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.auctionmod.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));
        cycleFocus = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.auctionmod.focus", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
        quickAuction = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.auctionmod.quick", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, category));
        toggleDisguise = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.auctionmod.disguise", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));

        // Nur System-Nachrichten (keine signierten Spieler-Chats) und keine Actionbar, damit nichts doppelt zählt.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                controller.onSystemMessage(message);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenu.consumeClick()) {
                client.setScreen(new AuctionScreen());
            }
            while (cycleFocus.consumeClick()) {
                Auction a = controller.manager().cycleFocus();
                controller.markDirty();
                AuctionController.toast(a == null
                    ? Theme.text("Keine laufende Auktion", Theme.MUTED)
                    : Theme.text("Fokus: ", Theme.MUTED).append(Theme.bold("#" + a.id + " " + a.itemName, Theme.accent(a))));
            }
            while (quickAuction.consumeClick()) {
                controller.quickStart();
            }
            while (toggleDisguise.consumeClick()) {
                config.disguiseEnabled = !config.disguiseEnabled;
                config.save();
                Disguise.apply();
                AuctionController.toast(Theme.text("Blockoptik ", Theme.MUTED)
                    .append(Theme.bold(config.disguiseEnabled ? "an" : "aus", config.disguiseEnabled ? Theme.MINT : Theme.RED)));
            }
            controller.tick();
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, Identifier.fromNamespaceAndPath(MOD_ID, "auctions"), AuctionHud::render);

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            controller.saveNow();
            controller.stages().removeAll();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> controller.saveNow());

        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            registerDevCommands();
            DevAutopilot.install();
        }
        LOG.info("Auction Mod geladen: {} Auktionen, {} Zahlungsmuster", controller.manager().auctions.size(), config.paymentPatterns.size());
    }

    /**
     * Nur in der Entwicklungsumgebung: simuliert Server-Nachrichten, um Tafel und Erkennung ohne echten Server zu testen.
     * In der fertigen Mod gibt es diesen Befehl nicht, damit niemand Gebote vortäuschen kann.
     */
    private static void registerDevCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
            ClientCommandManager.literal("auctiondev")
                .then(ClientCommandManager.literal("pay")
                    .then(ClientCommandManager.argument("player", StringArgumentType.word())
                        .then(ClientCommandManager.argument("amount", StringArgumentType.word())
                            .executes(ctx -> {
                                String line = StringArgumentType.getString(ctx, "player") + " paid you $" + StringArgumentType.getString(ctx, "amount");
                                controller.onSystemMessage(net.minecraft.network.chat.Component.literal(line));
                                return 1;
                            }))))
                .then(ClientCommandManager.literal("line")
                    .then(ClientCommandManager.argument("text", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            controller.onSystemMessage(net.minecraft.network.chat.Component.literal(StringArgumentType.getString(ctx, "text")));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("demo").executes(ctx -> {
                    long now = System.currentTimeMillis();
                    Auction a = Auction.bid(0, "minecraft:gilded_blackstone", "Gilded Blackstone", 1, Money.parseOrZero("3M"), 75_000, now);
                    a.itemValue = 8_100_000L;
                    a.antiSnipe = config.antiSnipe.copy();
                    controller.start(a);
                    controller.handlePayment(new Payment("Mathios7", 5_000_000, now, "demo"), now);
                    controller.handlePayment(new Payment("Bob_Builder", 3_500_000, now, "demo"), now);
                    controller.handlePayment(new Payment("Kid123", 250_000, now, "demo"), now);
                    return 1;
                }))));
    }

    public static void openMenu() {
        Minecraft.getInstance().setScreen(new AuctionScreen());
    }
}
