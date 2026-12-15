package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingObjectTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A belt controller emits cargo for the whole run, including distant segments. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.belt.BeltRenderer", remap = false)
abstract class BeltCargoPoseMixin {
    // At the first nudge the item pose has been pushed. Its attachment offset has
    // been computed for this partial tick but has not yet been applied.
    @Inject(method = "renderItem", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/engine_room/flywheel/lib/transform/TransformStack;"
                    + "of(Lcom/mojang/blaze3d/vertex/PoseStack;)"
                    + "Ldev/engine_room/flywheel/lib/transform/PoseTransformStack;"), require = 1)
    private void ringworld$followBelt(CallbackInfo ci,
            @Local(argsOnly = true) BeltBlockEntity owner,
            @Local(argsOnly = true) PoseStack stack,
            @Local(argsOnly = true) Vec3 base,
            @Local(ordinal = 1) Vec3 travel) {
        Minecraft client = Minecraft.getInstance();
        RingGeometry geometry = ClientRingState.geometry();
        net.minecraft.world.level.block.entity.BlockEntity blockOwner = (net.minecraft.world.level.block.entity.BlockEntity) (Object) owner;
        if (geometry == null || blockOwner.getLevel() != client.level) return;

        BlockPos block = blockOwner.getBlockPos();
        Vec3 eye = client.gameRenderer.getMainCamera().getPosition();
        Vec3 origin = Vec3.atLowerCornerOf(block).subtract(eye);
        Vec3 item = origin.add(base).add(travel);
        RingObjectTransform parent = RingDistortionTuning.object(geometry, eye, origin.x, origin.y, origin.z);
        RingObjectTransform relative = RingDistortionTuning.object(geometry, eye, item.x, item.y, item.z)
                .rigidRelativeTo(parent);
        Vec3 shift = relative.cameraLocalPosition().subtract(base);
        stack.translate(shift.x, shift.y, shift.z);
        stack.mulPose(Axis.ZP.rotation((float) relative.tangentAngleRadians()));
        // Preserve the renderer's own translation, lateral offset, spin, light and slope.
        stack.translate(-travel.x, -travel.y, -travel.z);
    }
}
