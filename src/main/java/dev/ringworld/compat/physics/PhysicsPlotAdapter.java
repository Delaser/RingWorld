package dev.ringworld.compat.physics;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Optional Sable public API, resolved once at startup. Never infer plot ownership from a large coordinate. */
public final class PhysicsPlotAdapter {
    private static volatile MethodHandle position;

    public static boolean active() {
        return position != null;
    }

    private static Vector3d center(Object pose) {
        try {
            return (Vector3d)position.invokeExact(pose);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot locate physics pose", failure);
        }
    }

    /** Move only the sample centre. The rotation point stays in private plot coordinates. */
    public static void placeSample(Object pose, RingGeometry ring, double eyeX, double eyeZ) {
        placeNear(center(pose), ring, eyeX, eyeZ);
    }

    public static void placeNear(Vector3d point, RingGeometry ring, double x, double z) {
        point.x = ring.nearestImageX(point.x, x);
        point.z = ring.nearestImageZ(point.z, z);
    }

    /** Resolve the complete world-space vector before the provider applies inverse rotation. */
    public static Vec3 attachment(Object pose, Level level, Vec3 point) {
        if (!active() || !(level instanceof ServerLevel world) || !RingWorldServer.periodic(world)) return point;
        var ring = RingWorldServer.geometryFor(world);
        var ref = center(pose);
        double x = ring.nearestImageX(point.x, ref.x);
        double z = ring.nearestImageZ(point.z, ref.z);
        return x == point.x && z == point.z ? point : new Vec3(x, point.y, z);
    }

    public static Vector3dc attachment(Object pose, Level level, Vector3dc point) {
        if (!active() || !(level instanceof ServerLevel world) || !RingWorldServer.periodic(world)) return point;
        var ring = RingWorldServer.geometryFor(world);
        var ref = center(pose);
        double x = ring.nearestImageX(point.x(), ref.x);
        double z = ring.nearestImageZ(point.z(), ref.z);
        return x == point.x() && z == point.z() ? point : new Vector3d(x, point.y(), z);
    }

    /** Bind only the storage contract. Never guess a plot from its address or version. */
    static ExternalChunkSpace.Provider bindPlots(Class<?> type) throws ReflectiveOperationException {
        var lookup = MethodHandles.publicLookup();
        var container = lookup.findStatic(type, "getContainer", MethodType.methodType(type, Level.class))
                .asType(MethodType.methodType(Object.class, Level.class));
        MethodHandle test;
        try {
            test = lookup.findVirtual(type, "inBounds", MethodType.methodType(boolean.class, int.class, int.class));
        } catch (NoSuchMethodException absent) {
            // Some providers expose chunk ownership as a value object. Do not substitute
            // the BlockPos overload, which takes block coordinates rather than chunks.
            var bounds = lookup.findVirtual(type, "inBounds", MethodType.methodType(boolean.class, ChunkPos.class));
            var chunk = lookup.findConstructor(ChunkPos.class, MethodType.methodType(void.class, int.class, int.class));
            test = MethodHandles.collectArguments(bounds, 1, chunk);
        }
        var bounds = test.asType(MethodType.methodType(boolean.class, Object.class, int.class, int.class));
        return (world, x, z) -> {
            try {
                Object plots = container.invokeExact(world);
                return plots != null && (boolean)bounds.invokeExact(plots, x, z);
            } catch (Throwable failure) {
                throw new IllegalStateException("Cannot resolve Sable chunk ownership", failure);
            }
        };
    }

    public static void register(String version, Steps steps) {
        var loader = PhysicsPlotAdapter.class.getClassLoader();
        try {
            var plots = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer", false, loader);
            ExternalChunkSpace.register(bindPlots(plots));
        } catch (ReflectiveOperationException | LinkageError failure) {
            throw new IllegalStateException("RingWorld cannot identify ship storage in Sable " + version
                    + ". Stopping before world load to avoid losing assembled ships.", failure);
        }
        RingWorldMod.LOGGER.info("RingWorld registered Sable {} plot ownership", version);

        // These capabilities can evolve separately. An optional hook must never remove
        // plot protection or make normal block packets rewrite private addresses.
        try {
            var pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3d", false, loader);
            position = MethodHandles.publicLookup()
                    .findVirtual(pose, "position", MethodType.methodType(org.joml.Vector3d.class))
                    .asType(MethodType.methodType(org.joml.Vector3d.class, Object.class));
        } catch (ReflectiveOperationException | LinkageError failure) {
            RingWorldMod.LOGGER.warn("Sable {} pose API changed. Ship seam tracking and reach adjustments are unavailable.",
                    version, failure);
        }
        try {
            steps.register(new BodyFlightAdapter());
            RingWorldMod.LOGGER.info("RingWorld registered Sable {} body motion", version);
        } catch (ReflectiveOperationException | ClassCastException | LinkageError failure) {
            RingWorldMod.LOGGER.warn("Sable {} body API changed. Ship wrap and flight ceiling corrections are unavailable.",
                    version, failure);
        }
    }

    /** The loader resolves its two event types before installing either callback. */
    @FunctionalInterface
    public interface Steps {
        void register(BodyFlightAdapter bodies) throws ReflectiveOperationException;
    }
}
