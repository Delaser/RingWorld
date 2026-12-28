package dev.ringworld.platform.forge;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.extensions.IForgePlayer;

/**
 * Keep the loader's default calls outside Mixin's bytecode rewriting. In particular,
 * Forge 47.4 and NeoForge 47.1 disagree on equality at the block reach boundary.
 */
public interface ForgePeriodicReach extends IForgePlayer {
    @Override default boolean canReach(BlockPos pos, double padding) {
        if (this instanceof ServerPlayer player) pos = RingInteractionReach.nearestBlock(player, pos);
        return IForgePlayer.super.canReach(pos, padding);
    }

    @Override default boolean canReach(Vec3 target, double padding) {
        if (this instanceof ServerPlayer player) target = RingInteractionReach.nearestPosition(player, target);
        return IForgePlayer.super.canReach(target, padding);
    }

    @Override default boolean isCloseEnough(Entity entity, double distance) {
        if (!(this instanceof ServerPlayer player) || !RingWorldServer.periodic(player.serverLevel()))
            return IForgePlayer.super.isCloseEnough(entity, distance);
        // Both normal and raw entity reach pass their final attribute-dependent distance here.
        var box = entity.getBoundingBox().inflate(entity.getPickRadius());
        return RingInteractionReach.nearestBox(player, box).distanceToSqr(player.getEyePosition()) < distance * distance;
    }
}
