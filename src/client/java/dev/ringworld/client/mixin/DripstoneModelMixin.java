package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ModelBlockRenderer.class)
abstract class DripstoneModelMixin {
    private static final String TESSELATE = "tesselateBlock(Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;"
            + "ZLnet/minecraft/util/RandomSource;JI";
    private static final String OFFSET = "Lnet/minecraft/world/level/block/state/BlockState;getOffset("
            + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;";

    @Group(name = "ringworld$modelOffset", min = 1, max = 1)
    @Redirect(method = TESSELATE + ")V", at = @At(value = "INVOKE", target = OFFSET), require = 0, expect = 0)
    private Vec3 ringworld$modelOffsetPosition(BlockState state, BlockGetter level, BlockPos position) {
        return state.getOffset(level, ClientRingState.dripstoneOffsetPosition(state, position));
    }

    // Both 47.x loaders delegate to this Forge-named overload. Its Minecraft offset call still uses SRG.
    @Group(name = "ringworld$modelOffset", min = 1, max = 1)
    @Redirect(method = TESSELATE + "Lnet/minecraftforge/client/model/data/ModelData;"
            + "Lnet/minecraft/client/renderer/RenderType;)V", remap = false,
            at = @At(value = "INVOKE", target = OFFSET, remap = true), require = 0, expect = 0)
    private Vec3 ringworld$forgeModelOffsetPosition(BlockState state, BlockGetter level, BlockPos position) {
        return state.getOffset(level, ClientRingState.dripstoneOffsetPosition(state, position));
    }
}
