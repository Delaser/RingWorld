package dev.ringworld.client.mixin.chart;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.ExternalChunkSpace;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Small Ships stores its stationary pose in synced NBT, independently of
 * vanilla's movement codec. Read that point in the hull's current chart for
 * both the glide and the final snap. The stored value remains authoritative.
 */
@Pseudo
@Mixin(targets = "com.talhanation.smallships.world.entity.ship.Ship", remap = false)
abstract class ChartRestPoseMixin {
    @ModifyExpressionValue(method = "holdRestPose()V", at = @At(value = "FIELD",
            target = "restPosition", opcode = Opcodes.GETFIELD), require = 0)
    private Vec3 ringworld$nearRestPosition(Vec3 point) {
        if (point == null) return null;
        var hull = (Entity) (Object) this;
        if (!hull.level().isClientSide) return point;
        var ring = ClientRingState.terrainGeometry();
        if (ring == null || ExternalChunkSpace.owns(hull.level(), ring,
                SectionPos.blockToSectionCoord(point.x), SectionPos.blockToSectionCoord(point.z))) {
            return point;
        }
        return ring.nearestImage(point, hull.position());
    }
}
