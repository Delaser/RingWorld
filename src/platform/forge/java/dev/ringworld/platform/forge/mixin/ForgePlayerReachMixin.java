package dev.ringworld.platform.forge.mixin;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.extensions.IForgePlayer;
import org.spongepowered.asm.mixin.Mixin;

/** Player directly implements IForgePlayer on both 47.x loaders. */
@Mixin(Player.class)
abstract class ForgePlayerReachMixin implements IForgePlayer {
    @Override public boolean canReach(BlockPos pos, double padding) {
        if ((Object)this instanceof ServerPlayer player) pos = RingInteractionReach.nearestBlock(player, pos);
        return IForgePlayer.super.canReach(pos, padding);
    }

    @Override public boolean canReach(Vec3 target, double padding) {
        if ((Object)this instanceof ServerPlayer player) target = RingInteractionReach.nearestPosition(player, target);
        return IForgePlayer.super.canReach(target, padding);
    }

    @Override public boolean isCloseEnough(Entity entity, double distance) {
        if (!((Object)this instanceof ServerPlayer player) || player.level().dimension() != Level.OVERWORLD)
            return IForgePlayer.super.isCloseEnough(entity, distance);
        // Both normal and raw entity reach pass their final attribute-dependent distance here.
        var box = entity.getBoundingBox().inflate(entity.getPickRadius());
        return RingInteractionReach.nearestBox(player, box).distanceToSqr(player.getEyePosition()) < distance * distance;
    }
}
