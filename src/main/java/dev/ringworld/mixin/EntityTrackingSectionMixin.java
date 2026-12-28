package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingTopology;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Let the engine keep type filtering, early exits and any additional entity rules. */
@Mixin(EntitySection.class)
abstract class EntityTrackingSectionMixin {
    // A name-only selector stops at the first overload. The return type moved
    // out of AbortableIterationConsumer in 26.3. Require both exact callers.
    @WrapOperation(method = {
            "getEntities(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/AbortableIterationConsumer$Continuation;",
            "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/AbortableIterationConsumer$Continuation;",
            "getEntities(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
            "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;"
    }, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/EntityAccess;getBoundingBox()Lnet/minecraft/world/phys/AABB;"),
            require = 2, allow = 2)
    private AABB ringworld$storedBounds(EntityAccess access, Operation<AABB> original) {
        AABB box = original.call(access);
        if (!(access instanceof Entity entity) || !(entity.level() instanceof ServerLevel world)
                || !RingWorldServer.periodic(world)) return box;
        var ring = RingWorldServer.geometryFor(world);
        return RingTopology.storageBox(ring, box);
    }
}
