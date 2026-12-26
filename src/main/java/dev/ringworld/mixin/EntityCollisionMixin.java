package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The broad phase can return a neighbour from another image. Build its shape in the query frame. */
@Mixin(EntityGetter.class)
public interface EntityCollisionMixin {
    @Redirect(method = "getEntityCollisions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    default AABB ringworld$collisionBounds(Entity candidate, Entity source, AABB query) {
        return RingWorldServer.localHitbox(candidate.level(), candidate.getBoundingBox(), query.getCenter());
    }

    @Redirect(method = "isUnobstructed", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    default AABB ringworld$placementBounds(Entity candidate, Entity source, VoxelShape query) {
        return RingWorldServer.localHitbox(candidate.level(), candidate.getBoundingBox(), query.bounds().getCenter());
    }
}
