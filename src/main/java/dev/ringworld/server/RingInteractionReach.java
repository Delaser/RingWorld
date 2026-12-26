package dev.ringworld.server;

import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingGeometry;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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
        if (!RingWorldServer.periodic(player.serverLevel())) return target;
        RingGeometry geometry = RingWorldServer.geometryFor(player.serverLevel());
        if (ExternalChunkSpace.owns(player.serverLevel(), geometry, BlockPos.containing(target))) return target;
        double z = geometry.nearestImageZ(target.z, player.getZ());
        double x = geometry.nearestImageX(target.x, player.getX());
        return x == target.x && z == target.z ? target : new Vec3(x, target.y, z);
    }

    private static final class ShipTransform {
        static final MethodHandle WORLD = lookup();

        private static MethodHandle lookup() {
            try {
                var api = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt", false,
                        RingInteractionReach.class.getClassLoader());
                return MethodHandles.publicLookup().findStatic(api, "toWorldCoordinates",
                        MethodType.methodType(Vec3.class, Level.class, Vec3.class));
            } catch (ReflectiveOperationException unavailable) {
                return null;
            }
        }
    }

    /** Adjust only a proven ship-to-world measurement, preserving the loader's comparison and padding. */
    public static double shipDistance(Level level, double x, double y, double z, double u, double v, double w,
                                      double original) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel world)
                || !RingWorldServer.periodic(world) || !Double.isFinite(original)) return original;
        RingGeometry geometry = RingWorldServer.geometryFor(world);
        boolean a = ExternalChunkSpace.owns(world, geometry, BlockPos.containing(x, y, z));
        boolean b = ExternalChunkSpace.owns(world, geometry, BlockPos.containing(u, v, w));
        if (a == b || ShipTransform.WORLD == null) return original;
        Vec3 first = new Vec3(x, y, z), second = new Vec3(u, v, w);
        Vec3 plot = a ? first : second;
        Vec3 physical;
        try {
            physical = (Vec3) ShipTransform.WORLD.invokeExact(level, plot);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot resolve ship interaction position", failure);
        }
        if (physical.equals(plot)) return original;
        return measuredDistance(geometry, a ? second : first, physical, original);
    }

    static double measuredDistance(RingGeometry geometry, Vec3 eye, Vec3 physical, double original) {
        double measured = eye.distanceToSqr(physical);
        // Keep a third-party denial, modified distance or untransformed position intact.
        if (!Double.isFinite(measured) || Math.abs(measured - original) > Math.ulp(measured) * 16)
            return original;
        double x = geometry.nearestImageX(physical.x, eye.x);
        double z = geometry.nearestImageZ(physical.z, eye.z);
        return x == physical.x && z == physical.z ? original : eye.distanceToSqr(x, physical.y, z);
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
