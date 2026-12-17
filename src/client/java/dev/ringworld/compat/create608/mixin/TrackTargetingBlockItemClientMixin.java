package dev.ringworld.compat.create608.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.compat.create608.RingCreate608Selection;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.compat.create608.RingCreate608TrackTargetingRelationship;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Physical-client half of Create's exact two-click targeting relationship. */
@Mixin(value = TrackTargetingBlockItem.class, remap = false)
public abstract class TrackTargetingBlockItemClientMixin {
    private static final String USE_ON =
            "useOn(Lnet/minecraft/world/item/context/UseOnContext;)"
                    + "Lnet/minecraft/world/InteractionResult;";

    @WrapOperation(
            method = USE_ON,
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/core/BlockPos;closerThan(Lnet/minecraft/core/Vec3i;D)Z"),
            require = 1, expect = 1, allow = 1)
    private boolean ringworld$nearestClientComparison(
            BlockPos receiver, Vec3i reference, double distance,
            Operation<Boolean> original,
            @Local(argsOnly = true) UseOnContext context) {
        RingGeometry geometry = ringworld$clientGeometry(context);
        if (geometry == null) return original.call(receiver, reference, distance);
        RingCreate608TrackTargetingRelationship relationship =
                ringworld$canonicalClientStackRelationship(context.getItemInHand(), geometry);
        return original.call(relationship.projectedReceiver(
                receiver, reference.getX(), reference.getZ(), geometry), reference, distance);
    }

    @WrapOperation(
            method = USE_ON,
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/core/BlockPos;subtract(Lnet/minecraft/core/Vec3i;)"
                            + "Lnet/minecraft/core/BlockPos;"),
            require = 1, expect = 1, allow = 1)
    private BlockPos ringworld$nearestClientRelativeTarget(
            BlockPos receiver, Vec3i reference, Operation<BlockPos> original,
            @Local(argsOnly = true) UseOnContext context) {
        RingGeometry geometry = ringworld$clientGeometry(context);
        if (geometry == null) return original.call(receiver, reference);
        RingCreate608TrackTargetingRelationship relationship =
                ringworld$canonicalClientStackRelationship(context.getItemInHand(), geometry);
        return original.call(relationship.projectedReceiver(
                receiver, reference.getX(), reference.getZ(), geometry), reference);
    }

    private static RingGeometry ringworld$clientGeometry(UseOnContext context) {
        Level level = context.getLevel();
        Minecraft client = Minecraft.getInstance();
        if (!level.isClientSide || level != client.level
                || !RingNether.periodic(level.dimension())) return null;
        return ClientRingState.terrainGeometry();
    }

    private static RingCreate608TrackTargetingRelationship ringworld$canonicalClientStackRelationship(
            ItemStack stack, RingGeometry geometry) {
        BlockPos selected = RingCreate608Selection.owner(stack);
        BezierTrackPointLocation bezier = RingCreate608Selection.curve(stack);
        if (selected == null)
            throw new IllegalStateException(
                    "qualified client Create targeting stack has no selected owner");
        RingCreate608TrackTargetingRelationship.requireCanonical(
                selected, geometry, "selected client ItemStack owner");
        BlockPos curveTarget = bezier == null ? null : bezier.curveTarget();
        if (curveTarget != null)
            RingCreate608TrackTargetingRelationship.requireCanonical(
                    curveTarget, geometry, "client Bezier ItemStack target");
        return new RingCreate608TrackTargetingRelationship(selected, curveTarget);
    }
}
