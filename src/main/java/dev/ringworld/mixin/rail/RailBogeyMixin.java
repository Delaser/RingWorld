package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.world.RingTrackSpace;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Compare both contacts in a single image. Only the resulting axle has a storage position. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.entity.CarriageBogey",
        "com.simibubi.create.content.trains.entity.CarriageBogey"
}, remap = false)
abstract class RailBogeyMixin {
    @Shadow public abstract ResourceKey<Level> getDimension();

    @WrapOperation(method = "getStress()D", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceTo(Lnet/minecraft/world/phys/Vec3;)D"), require = 0)
    private double ringworld$wheelSpacing(Vec3 lead, Vec3 trailing, Operation<Double> distance) {
        var ring = RingTrackSpace.geometry(getDimension());
        return distance.call(lead, RingTrackSpace.endpoint(ring, lead, trailing));
    }

    @WrapOperation(method = "getAnchorPosition(Z)Lnet/minecraft/world/phys/Vec3;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
            require = 0)
    private Vec3 ringworld$wheelSum(Vec3 lead, Vec3 trailing, Operation<Vec3> add) {
        var ring = RingTrackSpace.geometry(getDimension());
        return RingTrackSpace.axleSum(ring, add.call(lead, RingTrackSpace.endpoint(ring, lead, trailing)));
    }

    @ModifyExpressionValue(method = "updateAngles", at = {
            @At(value = "INVOKE", ordinal = 1, target = "Lcom/zurrtum/create/content/trains/entity/TravellingPoint;getPosition(Lcom/zurrtum/create/content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", ordinal = 1, target = "Lcom/simibubi/create/content/trains/entity/TravellingPoint;getPosition(Lcom/simibubi/create/content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;")
    }, require = 0)
    private Vec3 ringworld$wheelHeading(Vec3 trailing, @Local(ordinal = 0) Vec3 lead) {
        return RingTrackSpace.endpoint(RingTrackSpace.geometry(getDimension()), lead, trailing);
    }
}
