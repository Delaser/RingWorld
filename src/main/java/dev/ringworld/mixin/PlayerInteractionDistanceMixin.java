package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReceiver;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Change the compared box only. Keep the engine's reach, item rules and event handlers. */
@Mixin(Player.class)
abstract class PlayerInteractionDistanceMixin {
    @ModifyReceiver(method = {
            "isWithinBlockInteractionRange(Lnet/minecraft/core/BlockPos;D)Z",
            "isWithinEntityInteractionRange(Lnet/minecraft/world/phys/AABB;D)Z"
    }, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"),
            require = 2, allow = 2)
    private AABB ringworld$reachBox(AABB target, Vec3 eye) {
        return RingWorldServer.localHitbox(((Player) (Object) this).level(), target, eye);
    }

    @ModifyArg(method = "isWithinAttackRange", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/component/AttackRange;isInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/AABB;D)Z"),
            index = 1)
    private AABB ringworld$attackBox(AABB target) {
        Player player = (Player) (Object) this;
        return RingWorldServer.localHitbox(player.level(), target, player.position());
    }

    // Project before the union. Combining opposite chart edges first would let
    // a passenger pick up items along an entire lap, including distant players' drops.
    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"),
            require = 1, allow = 1)
    private AABB ringworld$ridingBox(AABB vehicle) {
        Player player = (Player) (Object) this;
        return RingWorldServer.localHitbox(player.level(), vehicle, player.position());
    }
}
