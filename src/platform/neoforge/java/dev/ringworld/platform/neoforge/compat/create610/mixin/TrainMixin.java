package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.TrackGraph;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps Create's inter-carriage spacing stress local across the periodic seam. */
@Mixin(value = Train.class, remap = false)
public abstract class TrainMixin {
    @Shadow public TrackGraph graph;

    @WrapOperation(method = "tick(Lnet/minecraft/world/level/Level;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr("
                            + "Lnet/minecraft/world/phys/Vec3;)D"),
            require = 1, expect = 1, allow = 1)
    private double ringworld$periodicCarriageSpacing(
            Vec3 currentLeadingAnchor, Vec3 previousTrailingAnchor,
            Operation<Double> original, @Local(name = "d") net.minecraft.resources.ResourceKey<Level> dimension) {
        if (dimension == null || !RingNether.periodic(dimension)
                || !(graph instanceof RingCreate610TrackGraphAccess access)
                || !access.ringworld$trackReady()) {
            return original.call(currentLeadingAnchor, previousTrailingAnchor);
        }
        return RingCreate610CarriageCoordinates.distanceSquared(
                currentLeadingAnchor, previousTrailingAnchor,
                access.ringworld$trackSchemaOrNull(), dimension == Level.NETHER);
    }
}
