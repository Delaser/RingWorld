package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.track.TrackPlacement;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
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
    @ModifyExpressionValue(
            method = "tryConnect(Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/item/ItemStack;ZZ)"
                    + "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get("
                    + "Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"),
            require = 1, expect = 1, allow = 1)
    private static Object ringworld$transientFirstEndpoint(
            Object original, @Local(argsOnly = true) Level level,
            @Local(argsOnly = true) BlockPos pos2) {
        if (!(original instanceof TrackPlacement.ConnectingFrom first)) return original;
        RingGeometry geometry = RingCreate610TrackRuntime.geometryFor(level);
        if (geometry == null) return original;
        double imageX = geometry.nearestImageX(first.pos().getX(), pos2.getX());
        double shift = imageX - first.pos().getX();
        if (shift == 0.0) return original;
        if (!Double.isFinite(imageX) || imageX < Integer.MIN_VALUE || imageX > Integer.MAX_VALUE)
            throw new IllegalStateException("Create track placement image is out of range");
        BlockPos imagePos = new BlockPos(
                (int) imageX, first.pos().getY(), first.pos().getZ());
        Vec3 imageEnd = first.end().add(shift, 0.0, 0.0);
        if (!Double.isFinite(imageEnd.x))
            throw new IllegalStateException("Create track placement end overflow");
        return new TrackPlacement.ConnectingFrom(
                imagePos, first.axis(), first.normal(), imageEnd);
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
        RingGeometry geometry = RingCreate610TrackRuntime.geometryFor(level);
        if (geometry == null || level.isClientSide()) return original;
        int x = geometry.wrapBlockX(original.getX());
        return x == original.getX()
                ? original : new BlockPos(x, original.getY(), original.getZ());
    }
}
