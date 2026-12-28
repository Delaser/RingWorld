package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.world.RingTrackSpace;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Resolve station and track-device directions without changing the graph or its branch tests. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.graph.TrackGraphHelper",
        "com.simibubi.create.content.trains.graph.TrackGraphHelper",
        "com.zurrtum.create.content.trains.station.StationBlockEntity",
        "com.simibubi.create.content.trains.station.StationBlockEntity"
}, remap = false)
abstract class RailLookupMixin {
    // Both the first contact relative to a block and each subsequent one-block
    // step must point the right way before Create normalizes and compares them.
    @WrapOperation(method = "getGraphLocationAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
            require = 0)
    private static Vec3 ringworld$walk(Vec3 next, Vec3 origin, Operation<Vec3> subtract,
            @Local(argsOnly = true) Level level) {
        var ring = RingTrackSpace.geometry(level.dimension());
        return subtract.call(RingTrackSpace.endpoint(ring, origin, next), origin);
    }

    @WrapOperation(method = "getGraphLocationAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceTo(Lnet/minecraft/world/phys/Vec3;)D"), require = 0)
    private static double ringworld$singleSegment(Vec3 from, Vec3 to, Operation<Double> distance,
            @Local(argsOnly = true) Level level) {
        var ring = RingTrackSpace.geometry(level.dimension());
        return distance.call(from, RingTrackSpace.endpoint(ring, from, to));
    }

    @WrapOperation(method = "assemble", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
            require = 0)
    private Vec3 ringworld$firstBogey(Vec3 next, Vec3 origin, Operation<Vec3> subtract) {
        if (!((Object) this instanceof BlockEntity station) || station.getLevel() == null)
            return subtract.call(next, origin);
        var ring = RingTrackSpace.geometry(station.getLevel().dimension());
        return subtract.call(RingTrackSpace.endpoint(ring, origin, next), origin);
    }
}
