package dev.ringworld.mixin;

import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Queues successful server block mutations for bounded atlas surface recapture. */
@Mixin(Level.class)
public abstract class LevelMixin {
    // On all three 1.20.1 loaders a non-null replaced state takes the success path.
    // Each invocation owns both states, including when placement triggers a nested mutation.
    @Redirect(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;setBlockState("
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState ringworld$queueAtlasRecapture(LevelChunk chunk, BlockPos position, BlockState updated,
                                                      boolean moving) {
        BlockState previous = chunk.setBlockState(position, updated, moving);
        if (previous != null && (Object) this instanceof ServerLevel world) {
            RingAtlasPregenerationService.blockChanged(world, position, previous, updated);
        }
        return previous;
    }
}
