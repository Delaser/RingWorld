package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTopology;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Selects the target image for native range checks. Each loader keeps its own reach rules. */
public final class RingInteractionReach {
    private RingInteractionReach() {}

    public static Vec3 nearestPosition(ServerPlayer player, Vec3 target) {
        if (player.serverLevel().dimension() != Level.OVERWORLD) return target;
        RingGeometry geometry = RingWorldServer.geometryFor(player.serverLevel());
        double x = geometry.nearestImageX(target.x, player.getX());
        return x == target.x ? target : new Vec3(x, target.y, target.z);
    }

    public static BlockPos nearestBlock(ServerPlayer player, BlockPos target) {
        Vec3 center = nearestPosition(player, Vec3.atCenterOf(target));
        return BlockPos.containing(center);
    }

    public static AABB nearestBox(ServerPlayer player, AABB box) {
        if (player.serverLevel().dimension() != Level.OVERWORLD) return box;
        return new RingTopology(RingWorldServer.geometryFor(player.serverLevel())).projectBoxNear(box, player.getX());
    }
}
