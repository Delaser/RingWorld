package dev.ringworld.platform.fabric.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.client.ClientRingState;
import org.spongepowered.asm.mixin.Pseudo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Indigo bypasses ModelBlockRenderer and computes its own model offset.
 * Keep the mesh in the presentation chart. Only the random seed uses canonical X. */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.render.AltModelBlockRendererImpl", remap = false)
abstract class IndigoDripstoneMixin {
    @ModifyArg(method = "tesselateBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"),
            index = 0, require = 0)
    private BlockPos ringworld$rendererOffsetPosition(BlockPos position, @Local(argsOnly = true) BlockState state) {
        return ClientRingState.dripstoneOffsetPosition(state, position);
    }
}
