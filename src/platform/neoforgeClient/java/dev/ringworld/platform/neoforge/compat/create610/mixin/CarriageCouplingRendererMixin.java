package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.entity.CarriageCouplingRenderer;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Presents a coupling's two canonical anchors as one compact relationship image. */
@Mixin(value = CarriageCouplingRenderer.class, remap = false)
abstract class CarriageCouplingRendererMixin {
    private static final String RENDER_ALL =
            "renderAll(Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;"
                    + "Lnet/minecraft/world/phys/Vec3;)V";

    @ModifyExpressionValue(method = RENDER_ALL,
            at = @At(value = "INVOKE",
                    target = "Lnet/createmod/catnip/data/Couple;getSecond()Ljava/lang/Object;"),
            require = 1, expect = 1, allow = 1)
    private static Object ringworld$firstAnchorNearCamera(
            Object original, @Local(argsOnly = true) Vec3 camera) {
        if (!(original instanceof Vec3 anchor) || !ringworld$activeOverworld()) return original;
        var geometry = ClientRingState.geometry();
        return RingCreate610CarriageCoordinates.couplingAnchorNearCamera(
                anchor, camera, geometry);
    }

    @ModifyExpressionValue(method = RENDER_ALL,
            at = @At(value = "INVOKE",
                    target = "Lnet/createmod/catnip/data/Couple;getFirst()Ljava/lang/Object;"),
            require = 1, expect = 1, allow = 1)
    private static Object ringworld$secondAnchorNearFirst(
            Object original, @Local(argsOnly = true) Vec3 camera) {
        if (!(original instanceof Vec3 anchor) || !ringworld$activeOverworld()) return original;
        var geometry = ClientRingState.geometry();
        return RingCreate610CarriageCoordinates.couplingAnchorNearCamera(
                anchor, camera, geometry);
    }

    private static boolean ringworld$activeOverworld() {
        Minecraft client = Minecraft.getInstance();
        return client.level != null && client.level.isClientSide
                && client.level.dimension() == Level.OVERWORLD
                && ClientRingState.geometry() != null;
    }
}
