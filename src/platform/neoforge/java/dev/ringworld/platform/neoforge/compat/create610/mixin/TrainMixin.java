package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.Unique;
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

    @Unique
    private static Vec3 ringworld$endpoint(Level level, ResourceKey<Level> key, Vec3 start, Vec3 point) {
        if (level == null || key == null || !RingNether.periodic(key)) return point;
        if (level.dimension() != key) {
            var server = level.getServer();
            if (server == null) return point;
            level = server.getLevel(key);
        }
        var geometry = dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime.geometryFor(level);
        if (geometry == null) return point;
        return new Vec3(geometry.nearestImageX(point.x, start.x), point.y, geometry.nearestImageZ(point.z, start.z));
    }

    @ModifyVariable(method = "findCollidingTrain", at = @At("HEAD"),
            argsOnly = true, ordinal = 1, require = 1, allow = 1)
    private Vec3 ringworld$collisionEnd(Vec3 end, @Local(argsOnly = true, ordinal = 0) Vec3 start,
                                       @Local(argsOnly = true) Level level, @Local(argsOnly = true) ResourceKey<Level> key) {
        return ringworld$endpoint(level, key, start, end);
    }

    // Create checks both contacts' dimension before sampling them. Keep the second
    // beside the first even if the peer straddles the antipode of the query.
    @ModifyExpressionValue(method = "findCollidingTrain", at = {
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/entity/TravellingPoint;getPosition(Lcom/simibubi/create/content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;")
    }, require = 2, allow = 2)
    private Vec3 ringworld$collisionContact(Vec3 position, @Local(argsOnly = true, ordinal = 0) Vec3 start,
                                           @Local(argsOnly = true) Level level, @Local(argsOnly = true) ResourceKey<Level> key,
                                           @Share("ringworld$peer") LocalRef<Vec3> peer) {
        Vec3 first = peer.get();
        Vec3 local = ringworld$endpoint(level, key, first == null ? start : first, position);
        peer.set(first == null ? local : null);
        return local;
    }
}
