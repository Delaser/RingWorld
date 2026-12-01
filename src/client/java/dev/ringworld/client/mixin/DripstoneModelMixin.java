package dev.ringworld.client.mixin;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import dev.ringworld.client.ClientRingState;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ModelBlockRenderer.class)
abstract class DripstoneModelMixin {
    @Redirect(method = "tesselateBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ringworld$modelOffsetPosition(BlockState state, BlockGetter level, BlockPos position) {
        return state.getOffset(level, ClientRingState.dripstoneOffsetPosition(state, position));
    }
}
