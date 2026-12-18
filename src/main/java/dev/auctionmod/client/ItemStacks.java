package dev.auctionmod.client;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.auctionmod.core.Auction;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Speichert das echte Item einer Auktion (Verzauberungen, Name, ...) als JSON und liest es wieder. */
public final class ItemStacks {
    private ItemStacks() {
    }

    private static HolderLookup.Provider registries() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.registryAccess() : null;
    }

    public static String encode(ItemStack stack) {
        HolderLookup.Provider p = registries();
        if (p == null || stack.isEmpty()) {
            return null;
        }
        try {
            ItemStack one = stack.copyWithCount(1);
            return ItemStack.CODEC.encodeStart(p.createSerializationContext(JsonOps.INSTANCE), one).result().map(Object::toString).orElse(null);
        } catch (RuntimeException e) {
            AuctionModClient.LOG.warn("Item konnte nicht gespeichert werden", e);
            return null;
        }
    }

    /** Das Item der Auktion: aus dem gespeicherten JSON, sonst nur aus der Item-ID. */
    public static ItemStack of(Auction a) {
        ItemStack s = null;
        HolderLookup.Provider p = registries();
        if (a.stackJson != null && p != null) {
            try {
                s = ItemStack.CODEC.parse(p.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(a.stackJson)).result().orElse(null);
            } catch (RuntimeException e) {
                s = null;
            }
        }
        if (s == null || s.isEmpty()) {
            Item it = BuiltInRegistries.ITEM.getValue(Identifier.tryParse(a.itemId));
            s = new ItemStack(it == null ? Items.BARRIER : it);
        }
        s.setCount(Math.max(1, Math.min(99, a.count)));
        return s;
    }

    /** Verzauberungen als kurze Texte, z. B. "Schärfe V". Bei Büchern die gespeicherten Verzauberungen. */
    public static List<String> enchantments(ItemStack stack) {
        List<String> out = new ArrayList<>();
        ItemEnchantments ench = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        for (var e : ench.entrySet()) {
            Holder<Enchantment> h = e.getKey();
            out.add(Enchantment.getFullname(h, e.getIntValue()).getString());
        }
        return out;
    }

    /** Farbe nach Seltenheit; gewöhnliche Items bekommen {@code fallback}. */
    public static int rarityColor(ItemStack stack, int fallback) {
        Rarity r = stack.getRarity();
        if (r == Rarity.COMMON) {
            return fallback;
        }
        Integer c = r.color().getColor();
        return c == null ? fallback : c;
    }
}
