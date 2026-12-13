package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.render.RingRenderView;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Converts canonical visibility bounds through the same immutable CPU view as vanilla. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.viewport.Viewport", remap = false)
abstract class SodiumViewportMixin {
    @Unique private RingRenderView ringworld$view;
    @Unique private FrustumIntersection ringworld$planes;
    @Unique private boolean ringworld$panorama;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ringworld$capture(@Coerce Object frustum, Vector3d position, CallbackInfo ci) {
        var geometry = ClientRingState.terrainGeometry();
        if (geometry != null && frustum instanceof SodiumSimpleFrustumAccessor accessor) {
            ringworld$view = RingRenderView.capture(geometry, new Vec3(position.x, position.y, position.z));
            ringworld$planes = accessor.ringworld$planes();
            ringworld$panorama = dev.ringworld.world.RingFilmWindow.active();
        }
    }

    @Unique private boolean ringworld$visible(AABB canonical) {
        AABB box = ringworld$view.bounds(canonical);
        return ringworld$planes.testAab((float)box.minX, (float)box.minY, (float)box.minZ,
                (float)box.maxX, (float)box.maxY, (float)box.maxZ);
    }

    @Inject(method = "isBoxVisible(IIIFFF)Z", at = @At("HEAD"), cancellable = true)
    private void ringworld$section(int x, int y, int z, float halfX, float halfY, float halfZ,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (ringworld$view != null) {
            // Build the reverse shot too. The native section radius still limits traversal.
            cir.setReturnValue(ringworld$panorama || ringworld$visible(new AABB((double)x - halfX, (double)y - halfY, (double)z - halfZ,
                    (double)x + halfX, (double)y + halfY, (double)z + halfZ)));
        }
    }

    // Embeddium also accepts direct block-entity bounds. Its infinite-extent sentinel stays visible.
    @Inject(method = "isBoxVisible(Lnet/minecraft/world/phys/AABB;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ringworld$object(AABB box, CallbackInfoReturnable<Boolean> cir) {
        if (ringworld$view != null && Double.isFinite(box.getSize())) cir.setReturnValue(ringworld$visible(box));
    }
}
