package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Sodium 0.5 and Embeddium 0.3 obtain the offset from the block state in their render context. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer", remap = false)
abstract class SodiumDripstoneOffsetMixin {
    @Redirect(method = "renderModel(Lme/jellysquid/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderContext;"
            + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;)V", require = 1, allow = 1,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset("
                            + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ringworld$modelOffset(BlockState state, BlockGetter world, BlockPos position) {
        return state.getOffset(world, ClientRingState.dripstoneOffsetPosition(state, position));
    }
}
