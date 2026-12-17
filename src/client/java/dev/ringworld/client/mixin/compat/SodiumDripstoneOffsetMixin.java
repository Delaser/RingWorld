package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.client.ClientRingState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Sodium samples model offsets in its own mesher instead of vanilla's ModelBlockRenderer. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer", remap = false)
abstract class SodiumDripstoneOffsetMixin {
    @ModifyArg(method = "renderModel", remap = false, index = 1, require = 0,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset("
                            + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private BlockPos ringworld$modelOffsetPosition(BlockPos position, @Local(argsOnly = true) BlockState state) {
        return ClientRingState.dripstoneOffsetPosition(state, position);
    }
}
