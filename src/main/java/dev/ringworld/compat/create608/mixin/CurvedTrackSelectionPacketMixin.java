package dev.ringworld.compat.create608.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.simibubi.create.content.trains.track.CurvedTrackSelectionPacket;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import dev.ringworld.compat.create608.RingCreate608TrackTargetingRelationship;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Canonicalizes exact curved-selection packet ownership before native mutation. */
@Mixin(value = CurvedTrackSelectionPacket.class, remap = false)
public abstract class CurvedTrackSelectionPacketMixin {
    private static final String APPLY =
            "applySettings(Lnet/minecraft/server/level/ServerPlayer;"
                    + "Lcom/simibubi/create/content/trains/track/TrackBlockEntity;)V";

    @Shadow @Final private BlockPos targetPos;
    @Unique private BlockPos ringworld$rawOwner;

    @Inject(method = "<init>(Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/core/BlockPos;IZI)V",
            at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$captureRawOwnership(
            BlockPos pos, BlockPos targetPos, int segment, boolean front, int slot,
            CallbackInfo ci) {
        ringworld$rawOwner = pos;
    }

    @Inject(method = APPLY, at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$validateOwnershipBeforeMutation(
            ServerPlayer player, TrackBlockEntity blockEntity, CallbackInfo ci) {
        RingGeometry geometry = ringworld$geometry(player, blockEntity);
        if (geometry == null) return;
        RingCreate608TrackTargetingRelationship canonical =
                RingCreate608TrackTargetingRelationship.canonicalOwnership(
                        ringworld$rawOwner == null ? blockEntity.getBlockPos() : ringworld$rawOwner, targetPos, geometry);
        BlockEntity owner = (BlockEntity) (Object) blockEntity;
        if (!canonical.selectedOwner().equals(owner.getBlockPos())) {
            throw new IllegalStateException(
                    "Create curved selection packet owner does not match the resolved TrackBlockEntity: "
                            + canonical.selectedOwner() + " != " + owner.getBlockPos());
        }
    }

    @ModifyExpressionValue(
            method = APPLY,
            at = @At(value = "FIELD", target =
                    "Lcom/simibubi/create/content/trains/track/CurvedTrackSelectionPacket;"
                            + "pos:Lnet/minecraft/core/BlockPos;"),
            require = 5, expect = 5, allow = 5)
    private BlockPos ringworld$canonicalSelectedOwner(
            BlockPos original, ServerPlayer player, TrackBlockEntity blockEntity) {
        RingGeometry geometry = ringworld$geometry(player, blockEntity);
        return geometry == null ? original
                : RingCreate608TrackTargetingRelationship.canonicalOwnership(
                        original, targetPos, geometry).selectedOwner();
    }

    @ModifyExpressionValue(
            method = APPLY,
            at = @At(value = "FIELD", target =
                    "Lcom/simibubi/create/content/trains/track/CurvedTrackSelectionPacket;"
                            + "targetPos:Lnet/minecraft/core/BlockPos;"),
            require = 2, expect = 2, allow = 2)
    private BlockPos ringworld$canonicalBezierTarget(
            BlockPos original, ServerPlayer player, TrackBlockEntity blockEntity) {
        RingGeometry geometry = ringworld$geometry(player, blockEntity);
        BlockEntity owner = (BlockEntity) (Object) blockEntity;
        return geometry == null ? original
                : RingCreate608TrackTargetingRelationship.canonicalOwnership(
                        owner.getBlockPos(), original, geometry).bezierTarget();
    }

    private static RingGeometry ringworld$geometry(
            ServerPlayer player, TrackBlockEntity blockEntity) {
        if (!(player.level() instanceof ServerLevel serverLevel)
                || !RingNether.periodic(serverLevel.dimension())) return null;
        BlockEntity owner = blockEntity == null ? null
                : (BlockEntity) (Object) blockEntity;
        if (owner == null || owner.getLevel() != serverLevel)
            throw new IllegalStateException(
                    "Create curved selection packet resolved against a stale or foreign level");
        RingGeometry geometry = RingWorldServer.geometryFor(serverLevel);
        if (geometry == null)
            throw new IllegalStateException(
                    "qualified Create curved selection has no server RingWorld geometry");
        return geometry;
    }
}
