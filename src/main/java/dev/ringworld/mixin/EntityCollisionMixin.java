package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The section lookup already found the neighbour. Test its shape in the query's frame. */
// Apply after ordinary placement replacements. Keep their obstruction rules
// and adjust only the physical box they already read from the entity.
@Mixin(value = EntityGetter.class, priority = 1500)
public interface EntityCollisionMixin {
    @WrapOperation(method = "getEntityCollisions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    default AABB ringworld$collisionBounds(Entity candidate, Operation<AABB> original,
                                           @Local(argsOnly = true) AABB query) {
        return RingWorldServer.localHitbox(candidate.level(), original.call(candidate), query.getCenter());
    }

    @WrapOperation(method = "isUnobstructed(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/shapes/VoxelShape;)Z",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    default AABB ringworld$placementBounds(Entity candidate, Operation<AABB> original,
                                           @Local(argsOnly = true) VoxelShape placement) {
        return RingWorldServer.localHitbox(candidate.level(), original.call(candidate), placement.bounds().getCenter());
    }
}
