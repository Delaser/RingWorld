package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.render.RingRenderView;
import net.caffeinemc.mods.sodium.client.render.viewport.frustum.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the renderer's own clip planes and apply the terrain transform before testing them. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.viewport.Viewport", remap = false)
abstract class SodiumViewportMixin {
    @Unique private static final float ringworld$sectionHalf = 9.125f;
    @Shadow @Final private Frustum frustum;
    @Unique private RingRenderView ringworld$view;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ringworld$capture(Frustum frustum, Vector3d position, CallbackInfo ci) {
        var geometry = ClientRingState.terrainGeometry();
        if (geometry != null) {
            ringworld$view = RingRenderView.capture(geometry, new Vec3(position.x, position.y, position.z));
        }
    }

    @Unique
    private boolean ringworld$visible(double x, double y, double z, float hx, float hy, float hz) {
        AABB box = ringworld$view.bounds(new AABB(x - hx, y - hy, z - hz, x + hx, y + hy, z + hz));
        return frustum.testAab((float)box.minX, (float)box.minY, (float)box.minZ,
                (float)box.maxX, (float)box.maxY, (float)box.maxZ);
    }

    // Some renderers pass the half extents. Section-only entry points use a block margin
    // of 1.125 blocks for overhanging meshes and one additional block for nearby sections.
    @Inject(method = "isBoxVisible(IIIFFF)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ringworld$box(int x, int y, int z, float hx, float hy, float hz, CallbackInfoReturnable<Boolean> cir) {
        if (ringworld$view != null) cir.setReturnValue(ringworld$visible(x, y, z, hx, hy, hz));
    }

    @Inject(method = "isBoxVisible(III)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ringworld$section(int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        float half = ringworld$sectionHalf;
        if (ringworld$view != null) cir.setReturnValue(ringworld$visible(x, y, z, half, half, half));
    }

    @Inject(method = "isBoxVisibleLooser(III)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ringworld$near(int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        float half = ringworld$sectionHalf + 1.0f;
        if (ringworld$view != null) cir.setReturnValue(ringworld$visible(x, y, z, half, half, half));
    }

    // Tree walkers already subtracted the camera and supply the padded half extent.
    @Inject(method = "isBoxVisibleDirect(FFFF)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void ringworld$leaf(float x, float y, float z, float half, CallbackInfoReturnable<Boolean> cir) {
        if (ringworld$view == null) return;
        AABB box = ringworld$view.relativeBounds(x, y, z, half);
        cir.setReturnValue(frustum.testAab((float)box.minX, (float)box.minY, (float)box.minZ,
                (float)box.maxX, (float)box.maxY, (float)box.maxZ));
    }

    // Preserve the renderer's three-way subtree decision, including fully visible nodes.
    @WrapOperation(method = "getBoxIntersectionDirect(FFFF)I", require = 0, allow = 1,
            at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/viewport/frustum/Frustum;"
                    + "intersectAab(FFFFFF)I"))
    private int ringworld$branch(Frustum planes, float minX, float minY, float minZ,
                                float maxX, float maxY, float maxZ, Operation<Integer> original) {
        if (ringworld$view == null) return original.call(planes, minX, minY, minZ, maxX, maxY, maxZ);
        AABB box = ringworld$view.bounds(new AABB(minX, minY, minZ, maxX, maxY, maxZ)
                .move(ringworld$view.camera()));
        return original.call(planes, (float)box.minX, (float)box.minY, (float)box.minZ,
                (float)box.maxX, (float)box.maxY, (float)box.maxZ);
    }
}
