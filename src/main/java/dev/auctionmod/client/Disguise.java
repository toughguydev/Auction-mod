package dev.auctionmod.client;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blockoptik: Ein Block sieht in diesem Client aus wie ein anderer und trägt dessen Namen.
 * Der Server und andere Spieler merken davon nichts; technisch bleibt der Block, was er ist.
 */
public final class Disguise {
    /** Wird als Ganzes ersetzt, weil Chunks auf Hintergrund-Threads gebaut werden und gleichzeitig lesen. */
    private static volatile Map<Block, Block> MAP = Map.of();
    private static final Map<Block, ItemStack> ITEM_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean enabled;
    /** Während das Menü echte Namen braucht, wird die Optik kurz umgangen. */
    private static final ThreadLocal<Boolean> BYPASS = ThreadLocal.withInitial(() -> false);

    private Disguise() {
    }

    public static void reload() {
        ModConfig c = AuctionModClient.config();
        Map<Block, Block> next = new IdentityHashMap<>();
        for (Map.Entry<String, String> e : c.disguises.entrySet()) {
            Block from = block(e.getKey());
            Block to = block(e.getValue());
            // Ketten (A -> B -> C) sind nicht erlaubt, sonst könnte sich die Optik im Kreis drehen
            if (from != null && to != null && from != to && !c.disguises.containsKey(e.getValue())) {
                next.put(from, to);
            }
        }
        ITEM_CACHE.clear();
        MAP = next;
        enabled = c.disguiseEnabled;
    }

    /** Neu laden und alle Chunks neu zeichnen, damit die Änderung sofort sichtbar ist. */
    public static void apply() {
        reload();
        Minecraft mc = Minecraft.getInstance();
        if (mc.levelRenderer != null && mc.level != null) {
            mc.levelRenderer.allChanged();
        }
    }

    private static Block block(String id) {
        Identifier rl = Identifier.tryParse(id);
        if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) {
            return null;
        }
        Block b = BuiltInRegistries.BLOCK.getValue(rl);
        return b == Blocks.AIR ? null : b;
    }

    public static boolean active() {
        return enabled && !MAP.isEmpty() && !BYPASS.get();
    }

    /** Zielblock oder {@code null}, wenn dieser Block nicht verkleidet ist. */
    public static Block target(Block block) {
        if (!active()) {
            return null;
        }
        return MAP.get(block);
    }

    public static BlockState targetState(BlockState state) {
        Block t = target(state.getBlock());
        return t == null ? null : t.defaultBlockState();
    }

    /** Für Items von verkleideten Blöcken: ein Stack des Zielblocks, nur fürs Zeichnen. */
    public static ItemStack targetStack(ItemStack stack) {
        if (!active() || stack.isEmpty() || !(stack.getItem() instanceof BlockItem bi)) {
            return null;
        }
        Block t = MAP.get(bi.getBlock());
        if (t == null || t.asItem() == net.minecraft.world.item.Items.AIR) {
            return null;
        }
        ItemStack base = ITEM_CACHE.computeIfAbsent(t, b -> new ItemStack(b.asItem()));
        return base.copyWithCount(stack.getCount());
    }

    public static Item targetItem(Item item) {
        if (!active() || !(item instanceof BlockItem bi)) {
            return null;
        }
        Block t = MAP.get(bi.getBlock());
        return t == null ? null : t.asItem();
    }

    /** Echter Name ohne Optik (für das Menü). */
    public static Component realName(Block block) {
        boolean prev = BYPASS.get();
        BYPASS.set(true);
        try {
            return block.getName();
        } finally {
            BYPASS.set(prev);
        }
    }

    public static Component realName(Item item) {
        boolean prev = BYPASS.get();
        BYPASS.set(true);
        try {
            return item.getName(new ItemStack(item));
        } finally {
            BYPASS.set(prev);
        }
    }

    public static <T> T bypass(java.util.function.Supplier<T> s) {
        boolean prev = BYPASS.get();
        BYPASS.set(true);
        try {
            return s.get();
        } finally {
            BYPASS.set(prev);
        }
    }
}
