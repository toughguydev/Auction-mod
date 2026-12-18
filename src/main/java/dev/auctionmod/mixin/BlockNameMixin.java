package dev.auctionmod.mixin;

import dev.auctionmod.client.Disguise;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Blockoptik: Name des Zielblocks. */
@Mixin(Block.class)
public abstract class BlockNameMixin {
    @Inject(method = "getName", at = @At("HEAD"), cancellable = true)
    private void auctionmod$disguise(CallbackInfoReturnable<MutableComponent> cir) {
        Block target = Disguise.target((Block) (Object) this);
        if (target != null) {
            cir.setReturnValue(target.getName());
        }
    }
}
