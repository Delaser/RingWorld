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
        return RingWorldServer.localHitbox(rider.level(), mount, rider.position());
    }
}
