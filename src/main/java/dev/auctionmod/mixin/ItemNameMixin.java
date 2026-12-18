package dev.auctionmod.mixin;

import dev.auctionmod.client.Disguise;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Blockoptik: Item-Name des Zielblocks (Tooltip, Hotbar-Anzeige). Eigene Namen per Amboss bleiben erhalten. */
@Mixin(Item.class)
public abstract class ItemNameMixin {
    @Inject(method = "getName(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/network/chat/Component;", at = @At("HEAD"), cancellable = true)
    private void auctionmod$disguise(ItemStack stack, CallbackInfoReturnable<Component> cir) {
        Item target = Disguise.targetItem((Item) (Object) this);
        if (target != null) {
            cir.setReturnValue(target.getName(target.getDefaultInstance()));
        }
    }
}
