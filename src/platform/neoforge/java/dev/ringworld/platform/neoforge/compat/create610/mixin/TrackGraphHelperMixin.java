package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.graph.TrackNode;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientLevelIdentity;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackTargetingRelationship;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Corrects exact native track graph lookups at the seam. */
@Mixin(value = TrackGraphHelper.class, remap = false)
public abstract class TrackGraphHelperMixin {
    @ModifyExpressionValue(
            method = "getBezierGraphLocationAt(Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction$AxisDirection;"
                    + "Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;)"
                    + "Lcom/simibubi/create/content/trains/graph/TrackGraphLocation;",
            at = @At(value = "INVOKE", target =
                    "Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;"
                            + "curveTarget()Lnet/minecraft/core/BlockPos;"),
            require = 1, expect = 1, allow = 1)
    private static BlockPos ringworld$compactBezierLookupKey(
            BlockPos original,
            @Local(argsOnly = true) Level level,
            @Local(argsOnly = true) BlockPos pos) {
        if (level == null || !RingNether.periodic(level.dimension())) return original;

        if (level instanceof ServerLevel) {
            RingGeometry geometry = RingCreate610TrackRuntime.geometryFor(level);
            if (geometry == null) {
                throw new IllegalStateException(
                        "qualified Create Bezier lookup is missing server RingWorld geometry");
            }
            return RingCreate610TrackTargetingRelationship.canonicalBezierLookupKey(
                    pos, original, geometry);
        }

        if (!level.isClientSide()) {
            throw new IllegalStateException(
                    "qualified Create Bezier lookup has an unsupported Overworld level");
        }
        if (!RingCreate610ClientLevelIdentity.owns(level)) return original;
        RingGeometry geometry = RingCreate610TrackRuntime.geometryFor(level);
        if (geometry == null) return original;
        return RingCreate610TrackTargetingRelationship.presentationBezierLookupKey(
                pos, original, geometry);
    }

    @ModifyExpressionValue(
            method = "getGraphLocationAt(Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction$AxisDirection;"
                    + "Lnet/minecraft/world/phys/Vec3;)"
                    + "Lcom/simibubi/create/content/trains/graph/TrackGraphLocation;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;"
                    + "distanceTo(Lnet/minecraft/world/phys/Vec3;)D"),
            require = 1, expect = 1, allow = 1)
    private static double ringworld$periodicSinglePieceDistance(
            double original, @Local(argsOnly = true) Level level,
            @Local(name = "frontNode") TrackNode front,
            @Local(name = "backNode") TrackNode back) {
        RingGeometry geometry = RingCreate610TrackRuntime.geometryFor(level);
        if (geometry == null || front == null || back == null) return original;
        Vec3 first = front.getLocation().getLocation();
        Vec3 second = back.getLocation().getLocation();
        double dx = geometry.shortestCircumferenceDelta(first.x, second.x);
        return Math.sqrt(dx * dx
                + (second.y - first.y) * (second.y - first.y)
                + (second.z - first.z) * (second.z - first.z));
    }
}
