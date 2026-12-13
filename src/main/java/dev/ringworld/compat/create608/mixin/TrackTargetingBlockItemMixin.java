package dev.ringworld.compat.create608.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.compat.create608.RingCreate608Selection;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import dev.ringworld.compat.create608.RingCreate608TrackTargetingRelationship;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Server half of Create's exact two-click track-target relationship adapter. */
@Mixin(value = TrackTargetingBlockItem.class, remap = false)
public abstract class TrackTargetingBlockItemMixin {
    private static final String USE_ON =
            "useOn(Lnet/minecraft/world/item/context/UseOnContext;)"
                    + "Lnet/minecraft/world/InteractionResult;";

    @WrapOperation(
            method = USE_ON,
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/core/BlockPos;closerThan(Lnet/minecraft/core/Vec3i;D)Z"),
            require = 1, expect = 1, allow = 1)
    private boolean ringworld$nearestServerComparison(
            BlockPos receiver, Vec3i reference, double distance,
            Operation<Boolean> original,
            @Local(argsOnly = true) UseOnContext context) {
        RingCreate608TrackTargetingRelationship relationship =
                ringworld$serverRelationship(context);
        return original.call(relationship == null ? receiver
                : relationship.projectedReceiver(receiver, reference.getX(), reference.getZ(),
                        ringworld$serverGeometry(context)), reference, distance);
    }

    @WrapOperation(
            method = USE_ON,
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/core/BlockPos;subtract(Lnet/minecraft/core/Vec3i;)"
                            + "Lnet/minecraft/core/BlockPos;"),
            require = 1, expect = 1, allow = 1)
    private BlockPos ringworld$nearestServerRelativeTarget(
            BlockPos receiver, Vec3i reference, Operation<BlockPos> original,
            @Local(argsOnly = true) UseOnContext context) {
        RingCreate608TrackTargetingRelationship relationship =
                ringworld$serverRelationship(context);
        BlockPos projected = relationship == null ? receiver
                : relationship.projectedReceiver(receiver, reference.getX(), reference.getZ(),
                        ringworld$serverGeometry(context));
        return original.call(projected, reference);
    }

    private static RingCreate608TrackTargetingRelationship ringworld$serverRelationship(
            UseOnContext context) {
        RingGeometry geometry = ringworld$serverGeometry(context);
        if (geometry == null) return null;
        return ringworld$canonicalStackRelationship(context.getItemInHand(), geometry);
    }

    private static RingGeometry ringworld$serverGeometry(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)
                || !RingNether.periodic(serverLevel.dimension())) return null;
        RingGeometry geometry = RingWorldServer.geometryFor(serverLevel);
        if (geometry == null)
            throw new IllegalStateException(
                    "qualified Create track targeting has no server RingWorld geometry");
        return geometry;
    }

    private static RingCreate608TrackTargetingRelationship ringworld$canonicalStackRelationship(
            ItemStack stack, RingGeometry geometry) {
        BlockPos selected = RingCreate608Selection.owner(stack);
        BezierTrackPointLocation bezier =
                RingCreate608Selection.curve(stack);
        if (selected == null)
            throw new IllegalStateException(
                    "qualified Create track targeting stack has no selected owner");
        RingCreate608TrackTargetingRelationship.requireCanonical(
                selected, geometry, "selected ItemStack owner");
        BlockPos curveTarget = bezier == null ? null : bezier.curveTarget();
        if (curveTarget != null)
            RingCreate608TrackTargetingRelationship.requireCanonical(
                    curveTarget, geometry, "Bezier ItemStack target");
        return new RingCreate608TrackTargetingRelationship(selected, curveTarget);
    }
}
