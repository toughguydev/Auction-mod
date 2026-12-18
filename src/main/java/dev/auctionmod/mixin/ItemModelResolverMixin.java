package dev.auctionmod.mixin;

import dev.auctionmod.client.Disguise;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Blockoptik: Items verkleideter Blöcke werden im Inventar, in der Hand und als Drop wie der Zielblock gezeichnet. */
@Mixin(ItemModelResolver.class)
public abstract class ItemModelResolverMixin {
    @ModifyVariable(method = "appendItemLayers", at = @At("HEAD"), argsOnly = true)
    private ItemStack auctionmod$disguise(ItemStack stack) {
        ItemStack target = Disguise.targetStack(stack);
        return target != null ? target : stack;
    }
}
