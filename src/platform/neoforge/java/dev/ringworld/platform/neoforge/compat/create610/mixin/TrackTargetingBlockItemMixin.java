package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackTargetingRelationship;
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
        RingCreate610TrackTargetingRelationship relationship =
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
            require = 2, expect = 2, allow = 2)
    private BlockPos ringworld$nearestServerRelativeTarget(
            BlockPos receiver, Vec3i reference, Operation<BlockPos> original,
            @Local(argsOnly = true) UseOnContext context) {
        RingCreate610TrackTargetingRelationship relationship =
                ringworld$serverRelationship(context);
        BlockPos projected = relationship == null ? receiver
                : relationship.projectedReceiver(receiver, reference.getX(), reference.getZ(),
                        ringworld$serverGeometry(context));
        return original.call(projected, reference);
    }

    private static RingCreate610TrackTargetingRelationship ringworld$serverRelationship(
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

    private static RingCreate610TrackTargetingRelationship ringworld$canonicalStackRelationship(
            ItemStack stack, RingGeometry geometry) {
        BlockPos selected = stack.get(AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS);
        BezierTrackPointLocation bezier =
                stack.get(AllDataComponents.TRACK_TARGETING_ITEM_BEZIER);
        if (selected == null)
            throw new IllegalStateException(
                    "qualified Create track targeting stack has no selected owner");
        RingCreate610TrackTargetingRelationship.requireCanonical(
                selected, geometry, "selected ItemStack owner");
        BlockPos curveTarget = bezier == null ? null : bezier.curveTarget();
        if (curveTarget != null)
            RingCreate610TrackTargetingRelationship.requireCanonical(
                    curveTarget, geometry, "Bezier ItemStack target");
        return new RingCreate610TrackTargetingRelationship(selected, curveTarget);
    }
}
