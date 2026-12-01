package dev.ringworld.client.mixin.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ringworld.client.render.RingObjectPose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
abstract class SodiumBlockEntityMixin {
    @Redirect(method = "renderBlockEntity", at = @At(value = "INVOKE", remap = true,
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V"))
    private static void ringworld$curveBlockEntity(PoseStack pose, double x, double y, double z) {
        RingObjectPose.translate(pose, x, y, z, false);
    }
}
