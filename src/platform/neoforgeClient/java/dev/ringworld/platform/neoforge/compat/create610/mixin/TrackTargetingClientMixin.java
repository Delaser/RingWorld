package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;
import com.simibubi.create.content.trains.track.TrackTargetingClient;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackTargetingRelationship;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackTargetingDiagnostics;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Maps canonical targeting components to one transient client preview chart. */
@Mixin(value = TrackTargetingClient.class, remap = false)
public abstract class TrackTargetingClientMixin {
    @WrapOperation(
            method = "clientTick()V",
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/world/item/ItemStack;get("
                            + "Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"),
            require = 2, expect = 2, allow = 2)
    private static Object ringworld$presentationComponent(
            ItemStack stack, DataComponentType<?> component,
            Operation<Object> original) {
        Object value = original.call(stack, component);
        Minecraft client = Minecraft.getInstance();
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.level == null || client.player == null
                || !RingNether.periodic(client.level.dimension())) return value;

        if (component == AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS
                && value instanceof BlockPos selected) {
            BezierTrackPointLocation bezier =
                    stack.get(AllDataComponents.TRACK_TARGETING_ITEM_BEZIER);
            BlockPos presentation = ringworld$image(
                    selected, bezier, client.player.getX(), client.player.getZ(), geometry).selectedOwner();
            RingCreate610TrackTargetingDiagnostics.recordPreview(selected, presentation);
            return presentation;
        }
        if (component == AllDataComponents.TRACK_TARGETING_ITEM_BEZIER
                && value instanceof BezierTrackPointLocation bezier) {
            BlockPos selected =
                    stack.get(AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS);
            if (selected == null)
                throw new IllegalStateException(
                        "qualified Create targeting preview has a Bezier without an owner");
            BlockPos image = ringworld$image(
                    selected, bezier, client.player.getX(), client.player.getZ(), geometry).bezierTarget();
            return new BezierTrackPointLocation(image, bezier.segment());
        }
        return value;
    }

    private static RingCreate610TrackTargetingRelationship ringworld$image(
            BlockPos selected, BezierTrackPointLocation bezier,
            double referenceX, double referenceZ, RingGeometry geometry) {
        RingCreate610TrackTargetingRelationship.requireCanonical(
                selected, geometry, "selected preview ItemStack owner");
        BlockPos curveTarget = bezier == null ? null : bezier.curveTarget();
        if (curveTarget != null)
            RingCreate610TrackTargetingRelationship.requireCanonical(
                    curveTarget, geometry, "preview Bezier ItemStack target");
        return new RingCreate610TrackTargetingRelationship(selected, curveTarget)
                .presentationImage(referenceX, referenceZ, geometry);
    }
}
