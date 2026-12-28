package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Select the mount's local image after any provider transform, before vanilla unions the boxes. */
@Mixin(Player.class)
abstract class MountedPickupMixin {
    @ModifyArg(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;minmax(Lnet/minecraft/world/phys/AABB;)Lnet/minecraft/world/phys/AABB;"),
            index = 0)
    private AABB ringworld$localMount(AABB mount) {
        Player rider = (Player) (Object) this;
        AABB local = RingWorldServer.localHitbox(rider.level(), mount, rider.getBoundingBox().getCenter());
        if (rider.level() instanceof net.minecraft.server.level.ServerLevel world && RingWorldServer.periodic(world)) {
            var ring = RingWorldServer.geometryFor(world);
            // Never extend a pickup into another coordinate space if the optional transform is absent.
            if (dev.ringworld.world.ExternalChunkSpace.owns(world, ring, net.minecraft.core.BlockPos.containing(local.getCenter()))
                    != dev.ringworld.world.ExternalChunkSpace.owns(world, ring, rider.blockPosition()))
                return rider.getBoundingBox();
        }
        return local;
    }
}
