package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingObjectTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityRenderer.class)
abstract class EntityRendererVisibilityMixin<T extends Entity> {
    @Shadow public abstract Vec3 getRenderOffset(T entity, float partialTick);

    @Redirect(method = "shouldRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/culling/Frustum;isVisible(Lnet/minecraft/world/phys/AABB;)Z", ordinal = 0))
    private boolean ringworld$visibleInTangentFrame(Frustum frustum, AABB box, T entity,
            Frustum originalFrustum, double cameraX, double cameraY, double cameraZ) {
        // Vanilla has already applied distance, noCulling and its fallback for invalid boxes.
        if (frustum.isVisible(box)) return true;
        Minecraft client = Minecraft.getInstance();
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || entity.level() != client.level || !Double.isFinite(box.getSize())) return false;

        // renderLevel selects a partial tick for this entity and seeds xOld/yOld/zOld
        // from the current position on its first frame, after this visibility test.
        float tick = client.getTimer().getGameTimeDeltaPartialTick(!client.level.tickRateManager().isEntityFrozen(entity));
        Vec3 anchor = entity.tickCount == 0 ? entity.position() : new Vec3(
                Mth.lerp((double)tick, entity.xOld, entity.getX()),
                Mth.lerp((double)tick, entity.yOld, entity.getY()),
                Mth.lerp((double)tick, entity.zOld, entity.getZ()));
        Vec3 offset = getRenderOffset(entity, tick);
        double x = anchor.x - cameraX + offset.x;
        double y = anchor.y - cameraY + offset.y;
        double z = anchor.z - cameraZ + offset.z;
        Vec3 eye = client.gameRenderer.getMainCamera().getPosition();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return false;
        RingObjectTransform pose = RingDistortionTuning.object(geometry, eye, x, y, z);
        AABB local = box.move(-entity.getX(), -entity.getY(), -entity.getZ());
        AABB curved = pose.rigidBounds(local).move(cameraX, cameraY, cameraZ);
        return Double.isFinite(curved.getSize()) && frustum.isVisible(curved);
    }
}
