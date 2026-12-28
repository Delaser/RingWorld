package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve vanilla hit ordering, passenger filters, margins and other mods' ray logic. */
@Mixin(ProjectileUtil.class)
abstract class ProjectileUtilMixin {
    @Unique private static final String RINGWORLD_PROJECTILE_RAY =
            "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;";

    @ModifyExpressionValue(method = RINGWORLD_PROJECTILE_RAY,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private static AABB ringworld$projectileBox(AABB box, Level level, Entity source, Vec3 start) {
        return RingWorldServer.localHitbox(level, box, start);
    }

    // Both the initial clip and the second clip after margin/obstruction handling
    // use the same local box. The two game implementations have different trailing flags.
    @Unique private static final String RINGWORLD_MULTI =
            "getManyEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;FLnet/minecraft/world/level/ClipContext$Block;";
    @ModifyExpressionValue(method = {RINGWORLD_MULTI + "Z)Ljava/util/Collection;",
            RINGWORLD_MULTI + "ZZ)Ljava/util/Collection;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"),
            require = 2)
    private static AABB ringworld$piercingBox(AABB box, Level level, Entity source, Vec3 start) {
        return RingWorldServer.localHitbox(level, box, start);
    }

    @ModifyExpressionValue(
            method = "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private static AABB ringworld$selectionBox(AABB box, Entity source, Vec3 start) {
        return RingWorldServer.localHitbox(source.level(), box, start);
    }
}
