package dev.ringworld.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.client.ClientRingState;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Group;

@Mixin(ModelBlockRenderer.class)
abstract class DripstoneModelMixin {
    private static final String OFFSET = "Lnet/minecraft/world/level/block/state/BlockState;getOffset("
            + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;";
    private static final String TESSELATE = "tesselateBlock(Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;"
            + "ZLnet/minecraft/util/RandomSource;JI";

    // NeoForge delegates the vanilla entry point to its ModelData/RenderType overload.
    @Group(name = "ringworld$modelOffset", min = 1, max = 1)
    @ModifyArg(method = TESSELATE + ")V", at = @At(value = "INVOKE", target = OFFSET), index = 1, require = 0)
    private BlockPos ringworld$modelOffsetPosition(BlockPos position, @Local(argsOnly = true) BlockState state) {
        return ClientRingState.dripstoneOffsetPosition(state, position);
    }

    @Group(name = "ringworld$modelOffset", min = 1, max = 1)
    @ModifyArg(method = TESSELATE + "Lnet/neoforged/neoforge/client/model/data/ModelData;"
            + "Lnet/minecraft/client/renderer/RenderType;)V", remap = false,
            at = @At(value = "INVOKE", target = OFFSET, remap = false), index = 1, require = 0)
    private BlockPos ringworld$neoModelOffsetPosition(BlockPos position, @Local(argsOnly = true) BlockState state) {
        return ClientRingState.dripstoneOffsetPosition(state, position);
    }
}
