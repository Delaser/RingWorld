package dev.ringworld.platform.fabric.client.mixin;

import dev.ringworld.client.ClientRingState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Indigo can tessellate terrain without calling the vanilla model renderer. Keep its offset in the collision chart. */
@Pseudo
@Mixin(targets = {
        "net.fabricmc.fabric.impl.client.indigo.renderer.render.BlockRenderContext",
        "net.fabricmc.fabric.impl.client.indigo.renderer.render.TerrainRenderContext"
}, remap = false)
abstract class IndigoDripstoneOffsetMixin {
    @Redirect(method = {"render", "tessellateBlock"}, require = 1, allow = 1,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset("
                            + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ringworld$modelOffset(BlockState state, BlockGetter world, BlockPos position) {
        return state.getOffset(world, ClientRingState.dripstoneOffsetPosition(state, position));
    }
}
