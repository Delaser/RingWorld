package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.entity.Carriage;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Measure the wheelbase in the same local chart as the two wheel assemblies. */
@Mixin(value = Carriage.class, remap = false)
abstract class CarriageMixin {
    @WrapOperation(method = "getAnchorDiff()D", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceTo(Lnet/minecraft/world/phys/Vec3;)D"),
            require = 1, expect = 1, allow = 1)
    private double ringworld$wheelbase(Vec3 lead, Vec3 tail, Operation<Double> original,
                                       @Local Carriage.DimensionalCarriageEntity owner) {
        Carriage carriage = (Carriage) (Object) this;
        boolean nether = RingNether.forGraph() != null && owner != null
                && owner == carriage.getDimensionalIfPresent(Level.NETHER);
        if ((nether || owner == carriage.getDimensionalIfPresent(Level.OVERWORLD))
                && carriage.train != null
                && carriage.train.graph instanceof RingCreate610TrackGraphAccess graph
                && graph.ringworld$trackReady()) {
            return RingCreate610CarriageCoordinates.distance(lead, tail, graph.ringworld$trackSchemaOrNull(), nether);
        }
        return original.call(lead, tail);
    }
}
