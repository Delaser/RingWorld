package dev.ringworld.mixin;

import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Capture the committed write, including bulk moves that bypass Level.setBlock.
 * The chunk already owns the coordinates and the previous state. A null result
 * denotes a failed or unchanged write. Generation workers are sampled on load.
 */
@Mixin(LevelChunk.class)
public abstract class LevelMixin {
    @Inject(method = "setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"))
    private void ringworld$queueAtlasRecapture(BlockPos position, BlockState state, boolean moving,
                                                CallbackInfoReturnable<BlockState> cir) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (cir.getReturnValue() != null && chunk.getLevel() instanceof ServerLevel world
                && world.getServer().isSameThread()) {
            dev.ringworld.server.ShipCollisionTerrain.changed(world, chunk, position);
            RingAtlasPregenerationService.blockChanged(world, chunk, position);
        }
    }
}
