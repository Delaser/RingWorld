package dev.ringworld.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Big Cannons clips candidate boxes directly, bypassing ProjectileUtil. */
@Pseudo
@Mixin(targets = "rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile", remap = false)
abstract class CannonProjectileMixin {
    @ModifyExpressionValue(method = "clipAndDamage()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"),
            remap = false, require = 0)
    private AABB ringworld$candidateBox(AABB box) {
        Entity projectile = (Entity) (Object) this;
        return RingWorldServer.localHitbox(projectile.level(), box, projectile.position());
    }
}
