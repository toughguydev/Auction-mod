package dev.auctionmod.mixin;

import dev.auctionmod.client.Disguise;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Blockoptik: verkleidete Blöcke bekommen das Modell (und damit Textur und Partikel) des Zielblocks. */
@Mixin(BlockModelShaper.class)
public abstract class BlockModelShaperMixin {
    @Inject(method = "getBlockModel", at = @At("HEAD"), cancellable = true)
    private void auctionmod$disguise(BlockState state, CallbackInfoReturnable<BlockStateModel> cir) {
        BlockState target = Disguise.targetState(state);
        if (target != null) {
            cir.setReturnValue(((BlockModelShaper) (Object) this).getBlockModel(target));
        }
    }
}
