package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Queues successful server block mutations for bounded atlas surface recapture. */
@Mixin(Level.class)
public abstract class LevelMixin {
    // LevelChunk returns the actual replaced state. Keep it local to this setBlock call,
    // including across nested neighbour updates, without re-reading a changed chunk.
    @ModifyExpressionValue(
            method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;setBlockState("
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState ringworld$rememberReplacedState(BlockState replaced,
                                                       @Share("ringworld$replaced") LocalRef<BlockState> previous) {
        previous.set(replaced);
        return replaced;
    }

    @Inject(
            method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void ringworld$queueAtlasRecapture(BlockPos position, BlockState state,
                                                int flags, int recursionLeft,
                                                CallbackInfoReturnable<Boolean> cir,
                                                @Share("ringworld$replaced") LocalRef<BlockState> previous) {
        if (cir.getReturnValueZ() && (Object)this instanceof ServerLevel world) {
            RingAtlasPregenerationService.blockChanged(world, position, previous.get(), state);
        }
    }
}
