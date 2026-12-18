package dev.auctionmod.mixin;

import dev.auctionmod.client.Disguise;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Blockoptik: Render-Schicht des Zielblocks, damit z. B. Glas-Optik durchsichtig bleibt. */
@Mixin(ItemBlockRenderTypes.class)
public abstract class ItemBlockRenderTypesMixin {
    @Inject(method = "getChunkRenderType", at = @At("HEAD"), cancellable = true)
    private static void auctionmod$disguise(BlockState state, CallbackInfoReturnable<ChunkSectionLayer> cir) {
        BlockState target = Disguise.targetState(state);
        if (target != null) {
            cir.setReturnValue(ItemBlockRenderTypes.getChunkRenderType(target));
        }
    }
}
