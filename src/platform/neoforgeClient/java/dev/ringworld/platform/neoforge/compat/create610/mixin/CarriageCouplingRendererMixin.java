package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageCouplingRenderer;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
        var geometry = ClientRingState.terrainGeometry();
        return RingCreate610CarriageCoordinates.couplingAnchorNearCamera(
                anchor, camera, geometry);
    }

    @ModifyExpressionValue(method = RENDER_ALL,
            at = @At(value = "INVOKE",
                    target = "Lnet/createmod/catnip/data/Couple;getFirst()Ljava/lang/Object;"),
            require = 1, expect = 1, allow = 1)
    private static Object ringworld$secondAnchorNearCamera(
            Object original, @Local(argsOnly = true) Vec3 camera) {
        if (!(original instanceof Vec3 anchor) || !ringworld$activeOverworld()) return original;
        var geometry = ClientRingState.terrainGeometry();
        return RingCreate610CarriageCoordinates.couplingAnchorNearCamera(
                anchor, camera, geometry);
    }

    // Keep the 64-block visibility check intrinsic. Only the renderer locals change,
    // so the bogeys retain their original anchors for simulation and later frames.
    @Inject(method = RENDER_ALL,
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lcom/simibubi/create/content/trains/entity/CarriageCouplingRenderer;"
                            + "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I"),
            require = 1, expect = 1, allow = 1)
    private static void ringworld$placeEndpoints(
            PoseStack stack, MultiBufferSource buffers, Vec3 camera, CallbackInfo ci,
            @Local(name = "entity") CarriageContraptionEntity first,
            @Local(name = "entity2") CarriageContraptionEntity second,
            @Local(name = "partialTicks") float partialTicks,
            @Local(name = "anchor") LocalRef<Vec3> start,
            @Local(name = "anchor2") LocalRef<Vec3> end) {
        if (!ringworld$activeOverworld()) return;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        start.set(ringworld$endpoint(geometry, camera, first.getPosition(partialTicks), start.get()));
        end.set(ringworld$endpoint(geometry, camera, second.getPosition(partialTicks), end.get()));
    }

    private static Vec3 ringworld$endpoint(RingGeometry geometry, Vec3 camera, Vec3 owner, Vec3 point) {
        var pose = RingDistortionTuning.object(geometry, camera,
                owner.x - camera.x, owner.y - camera.y, owner.z - camera.z);
        return camera.add(pose.rigidAttachment(geometry, owner, point));
    }

    // The projected second anchor already includes its own carriage's translation.
    @ModifyExpressionValue(method = RENDER_ALL,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)"
                            + "Lnet/minecraft/world/phys/Vec3;"),
            require = 1, expect = 1, allow = 1)
    private static Vec3 ringworld$secondHead(Vec3 original, @Local(name = "anchor2") Vec3 end) {
        return ringworld$activeOverworld() ? end : original;
    }

    private static boolean ringworld$activeOverworld() {
        Minecraft client = Minecraft.getInstance();
        return client.level != null && client.level.isClientSide
                && RingNether.periodic(client.level.dimension())
                && ClientRingState.terrainGeometry() != null;
    }
}
