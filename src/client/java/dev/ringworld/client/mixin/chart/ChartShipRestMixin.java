package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.ClientRingState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The synchronized pose is canonical, while the observing ship can be many full laps away. */
@Pseudo
@Mixin(targets = "com.talhanation.smallships.world.entity.ship.Ship", remap = false)
abstract class ChartShipRestMixin {
    @Shadow private Vec3 restPosition;

    @Redirect(method = "holdRestPose()V", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lcom/talhanation/smallships/world/entity/ship/Ship;restPosition:Lnet/minecraft/world/phys/Vec3;"),
            require = 0, remap = false)
    private Vec3 ringworld$restPose(@Coerce Object owner) {
        return ringworld$localPose();
    }

    @Redirect(method = "holdRestPose()V", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lcom/talhanation/smallships/world/entity/ship/Ship;restPosition:Lnet/minecraft/class_243;"),
            require = 0, remap = false)
    private Vec3 ringworld$intermediaryRestPose(@Coerce Object owner) {
        return ringworld$localPose();
    }

    @Unique
    private Vec3 ringworld$localPose() {
        var ship = (Entity) (Object) this;
        var point = restPosition;
        if (point == null || !ship.level().isClientSide()) return point;
        var ring = ClientRingState.terrainGeometry();
        if (ring == null) return point;
        double x = ring.nearestImageX(point.x, ship.getX());
        double z = ring.nearestImageZ(point.z, ship.getZ());
        return x == point.x && z == point.z ? point : new Vec3(x, point.y, z);
    }
}
