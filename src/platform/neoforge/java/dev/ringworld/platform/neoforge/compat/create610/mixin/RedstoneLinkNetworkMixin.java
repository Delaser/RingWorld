package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingBlockCoordinates;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve Create's frequency, strength and configured range rules. Only the distance is periodic. */
@Mixin(targets = "com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler", remap = false)
abstract class RedstoneLinkNetworkMixin {
    // The static range predicate lacks a world. Scope geometry to each of the two
    // calls (sampling transmitters and notifying listeners), never to a network's lifetime.
    @Unique private static final ThreadLocal<RingGeometry> ringworld$linkGeometry = new ThreadLocal<>();

    @WrapOperation(method = "updateNetworkOf", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/redstone/link/RedstoneLinkNetworkHandler;"
                    + "withinRange(Lcom/simibubi/create/content/redstone/link/IRedstoneLinkable;"
                    + "Lcom/simibubi/create/content/redstone/link/IRedstoneLinkable;)Z"),
            require = 2, allow = 2)
    private boolean ringworld$rangeInLevel(IRedstoneLinkable source, IRedstoneLinkable target,
                                            Operation<Boolean> original,
                                            @Local(argsOnly = true) LevelAccessor world) {
        if (source == target) return original.call(source, target);
        RingGeometry geometry = world instanceof ServerLevel level && RingNether.periodic(level.dimension())
                ? RingWorldServer.geometryFor(level) : null;
        RingGeometry previous = ringworld$linkGeometry.get();
        // Keep ordinary short links out of the scope setter on busy networks.
        if (previous == null && geometry != null
                && Math.abs((long) source.getLocation().getX() - target.getLocation().getX())
                        <= geometry.circumferenceBlocks() / 2) return original.call(source, target);
        if (previous == geometry) return original.call(source, target);
        try {
            ringworld$linkGeometry.set(geometry);
            return original.call(source, target);
        } finally {
            if (previous == null) ringworld$linkGeometry.remove();
            else ringworld$linkGeometry.set(previous);
        }
    }

    @WrapOperation(method = "withinRange", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;closerThan(Lnet/minecraft/core/Vec3i;D)Z"),
            require = 1, allow = 1)
    private static boolean ringworld$localDistance(BlockPos from, Vec3i to, double range,
                                                    Operation<Boolean> original) {
        RingGeometry geometry = ringworld$linkGeometry.get();
        if (geometry != null && to instanceof BlockPos position
                && Math.abs((long) from.getX() - position.getX()) > geometry.circumferenceBlocks() / 2) {
            to = RingBlockCoordinates.nearestImageBlockPos(position, from.getX(), geometry);
        }
        return original.call(from, to, range);
    }
}
