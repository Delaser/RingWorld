package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.graph.TrackGraph;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps Create bogey wheel relationships local while retaining canonical ownership anchors. */
@Mixin(value = CarriageBogey.class, remap = false)
public abstract class CarriageBogeyMixin {
    @Shadow public Carriage carriage;

    @Shadow public abstract ResourceKey<Level> getDimension();

    // Create derives yaw and pitch from leading minus trailing. Keep both
    // contact points in one chart for that subtraction only. The stored
    // track points and the signed travel used for wheel spin stay untouched.
    @ModifyExpressionValue(
            method = "updateAngles(Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;D)V",
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lcom/simibubi/create/content/trains/entity/TravellingPoint;"
                            + "getPosition(Lcom/simibubi/create/content/trains/graph/TrackGraph;)"
                            + "Lnet/minecraft/world/phys/Vec3;"),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$trailingContactNearLead(Vec3 trailing, @Local Vec3 leading) {
        RingTrackCompatibilitySchema schema = ringworld$schema();
        return schema == null ? trailing
                : RingCreate610CarriageCoordinates.nearestImage(trailing, leading, schema, getDimension() == Level.NETHER);
    }

    @WrapOperation(method = "getStress()D", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceTo("
                    + "Lnet/minecraft/world/phys/Vec3;)D"),
            require = 1, expect = 1, allow = 1)
    private double ringworld$periodicWheelDistance(
            Vec3 first, Vec3 second, Operation<Double> original) {
        RingTrackCompatibilitySchema schema = ringworld$schema();
        if (schema == null) return original.call(first, second);
        return RingCreate610CarriageCoordinates.distance(first, second, schema, getDimension() == Level.NETHER);
    }

    @WrapOperation(method = "getAnchorPosition(Z)Lnet/minecraft/world/phys/Vec3;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;add("
                    + "Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$canonicalLocalAnchorSum(
            Vec3 first, Vec3 second, Operation<Vec3> original) {
        RingTrackCompatibilitySchema schema = ringworld$schema();
        if (schema == null) return original.call(first, second);
        // Native scales this sum by 0.5 immediately after the audited call.
        return RingCreate610CarriageCoordinates.canonicalMidpoint(first, second, schema, getDimension() == Level.NETHER)
                .scale(2.0);
    }

    private RingTrackCompatibilitySchema ringworld$schema() {
        if (!RingNether.periodic(getDimension()) || carriage == null || carriage.train == null)
            return null;
        TrackGraph graph = carriage.train.graph;
        if (!(graph instanceof RingCreate610TrackGraphAccess access)
                || !access.ringworld$trackReady()) return null;
        return access.ringworld$trackSchemaOrNull();
    }
}
