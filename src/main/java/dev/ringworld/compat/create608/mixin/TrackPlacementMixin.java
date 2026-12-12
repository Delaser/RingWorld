package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.track.TrackPlacement;
import dev.ringworld.compat.create608.RingCreate608TrackRuntime;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Gives native placement transient local geometry while keeping every owner canonical. */
@Mixin(value = TrackPlacement.class, remap = false)
public abstract class TrackPlacementMixin {
    @ModifyExpressionValue(method = "tryConnect",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/NbtUtils;readBlockPos(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/core/BlockPos;"),
            require = 1, allow = 1)
    private static BlockPos ringworld$firstPosition(BlockPos first, @Local(argsOnly = true) Level level,
                                                    @Local(argsOnly = true) BlockPos second) {
        var ring = RingCreate608TrackRuntime.geometryFor(level);
        return ring == null ? first : new BlockPos((int) ring.nearestImageX(first.getX(), second.getX()),
                first.getY(), first.getZ());
    }

    @ModifyExpressionValue(method = "tryConnect",
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lnet/createmod/catnip/math/VecHelper;readNBT(Lnet/minecraft/nbt/ListTag;)Lnet/minecraft/world/phys/Vec3;"),
            require = 1, allow = 1)
    private static Vec3 ringworld$firstEnd(Vec3 end, @Local(argsOnly = true) Level level,
                                            @Local(argsOnly = true) BlockPos second) {
        var ring = RingCreate608TrackRuntime.geometryFor(level);
        return ring == null ? end : new Vec3(ring.nearestImageX(end.x, second.getX()), end.y, end.z);
    }

    @ModifyExpressionValue(
            method = "placeTracks(Lnet/minecraft/world/level/Level;"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Z)"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;",
            at = @At(value = "FIELD", target = "Lcom/simibubi/create/content/trains/track/"
                    + "TrackPlacement$PlacementInfo;pos1:Lnet/minecraft/core/BlockPos;"),
            require = 1, expect = 1, allow = 1)
    private static BlockPos ringworld$canonicalFirstOwner(
            BlockPos original, @Local(argsOnly = true) Level level) {
        return canonical(original, level);
    }

    @ModifyExpressionValue(
            method = "placeTracks(Lnet/minecraft/world/level/Level;"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Z)"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;",
            at = @At(value = "FIELD", target = "Lcom/simibubi/create/content/trains/track/"
                    + "TrackPlacement$PlacementInfo;pos2:Lnet/minecraft/core/BlockPos;"),
            require = 1, expect = 1, allow = 1)
    private static BlockPos ringworld$canonicalSecondOwner(
            BlockPos original, @Local(argsOnly = true) Level level) {
        return canonical(original, level);
    }

    @ModifyVariable(
            method = "placeTracks(Lnet/minecraft/world/level/Level;"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Z)"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0,
            require = 1, expect = 1, allow = 1)
    private static BlockPos ringworld$canonicalFirstTarget(
            BlockPos original, @Local(argsOnly = true) Level level) {
        return canonical(original, level);
    }

    @ModifyVariable(
            method = "placeTracks(Lnet/minecraft/world/level/Level;"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Z)"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;",
            at = @At("HEAD"), argsOnly = true, ordinal = 1,
            require = 1, expect = 1, allow = 1)
    private static BlockPos ringworld$canonicalSecondTarget(
            BlockPos original, @Local(argsOnly = true) Level level) {
        return canonical(original, level);
    }

    private static BlockPos canonical(BlockPos original, Level level) {
        RingGeometry geometry = RingCreate608TrackRuntime.geometryFor(level);
        if (geometry == null || level.isClientSide()) return original;
        int x = geometry.wrapBlockX(original.getX());
        return x == original.getX()
                ? original : new BlockPos(x, original.getY(), original.getZ());
    }
}
