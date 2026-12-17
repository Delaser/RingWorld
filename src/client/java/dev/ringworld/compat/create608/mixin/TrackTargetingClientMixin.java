package dev.ringworld.compat.create608.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;
import com.simibubi.create.content.trains.track.TrackTargetingClient;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.compat.create608.RingCreate608TrackTargetingRelationship;
import dev.ringworld.compat.create608.RingCreate608TrackTargetingDiagnostics;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Maps canonical targeting components to one transient client preview chart. */
@Mixin(value = TrackTargetingClient.class, remap = false)
public abstract class TrackTargetingClientMixin {
    // Both positions come from the same NBT selection. Keep the second
    // point in the first point's presentation chart even across X=0.
    @ModifyExpressionValue(method = "clientTick", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/nbt/NbtUtils;readBlockPos(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/core/BlockPos;"),
            require = 1, allow = 1)
    private static BlockPos ringworld$presentOwner(BlockPos selected) {
        var client = Minecraft.getInstance();
        if (client.player == null) return selected;
        BlockPos result = ringworld$image(selected, client.player.getX());
        RingCreate608TrackTargetingDiagnostics.recordPreview(selected, result);
        return result;
    }

    @ModifyExpressionValue(method = "clientTick", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/nbt/NbtUtils;readBlockPos(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/core/BlockPos;"),
            require = 1, allow = 1)
    private static BlockPos ringworld$presentCurve(BlockPos target, @Local(ordinal = 0) BlockPos selected) {
        return ringworld$image(target, selected.getX());
    }

    private static BlockPos ringworld$image(BlockPos point, double reference) {
        var level = Minecraft.getInstance().level;
        var ring = ClientRingState.terrainGeometry();
        if (level == null || !RingNether.periodic(level.dimension()) || ring == null) return point;
        return new BlockPos((int)ring.nearestImageX(point.getX(), reference), point.getY(), point.getZ());
    }
}
