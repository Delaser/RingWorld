package dev.ringworld.mixin;

import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.function.Predicate;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve vanilla hit ordering, passenger filters, margins and other mods' ray logic. */
@Mixin(ProjectileUtil.class)
abstract class ProjectileUtilMixin {
    @Unique private static final String RINGWORLD_PROJECTILE_RAY =
            "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;";

    @Redirect(method = RINGWORLD_PROJECTILE_RAY,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private static AABB ringworld$projectileBox(Entity candidate, Level level, Entity source, Vec3 start, Vec3 end, AABB query, Predicate<Entity> filter, float margin) {
        return RingWorldServer.localHitbox(level, candidate.getBoundingBox(), start);
    }

    // This overload reconstructs the hit from the canonical entity position after clipping.
    // Keep an upstream hit that is already in the ray's image, including a custom impact point.
    @Inject(method = RINGWORLD_PROJECTILE_RAY, at = @At("RETURN"), cancellable = true)
    private static void ringworld$localImpact(Level level, Entity source, Vec3 start, Vec3 end, AABB query,
            Predicate<Entity> filter, float margin, CallbackInfoReturnable<EntityHitResult> cir) {
        EntityHitResult hit = cir.getReturnValue();
        if (hit == null) return;
        Vec3 point = hit.getLocation();
        Vec3 local = RingWorldServer.nearestServerPosition(level, point, start);
        if (local != point) cir.setReturnValue(new EntityHitResult(hit.getEntity(), local));
    }

    @Redirect(
            method = "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private static AABB ringworld$selectionBox(Entity candidate, Entity source, Vec3 start, Vec3 end, AABB query, Predicate<Entity> filter, double distance) {
        return RingWorldServer.localHitbox(source.level(), candidate.getBoundingBox(), start);
    }
}
