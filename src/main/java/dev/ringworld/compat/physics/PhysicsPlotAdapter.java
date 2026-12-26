package dev.ringworld.compat.physics;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.ExternalChunkSpace;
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

    /** Only the world-space centre changes. The private plot and rotation point are invariant. */
    public static void placeSample(Object pose, dev.ringworld.world.RingGeometry ring, double eyeX) {
        try {
            var point = (org.joml.Vector3d)position.invokeExact(pose);
            point.x = ring.nearestImageX(point.x, eyeX);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot locate physics pose", failure);
        }
    }

    /** Resolve a world-space attachment in the same chart as its reference pose. */
    public static double attachmentX(Object pose, Level level, double x) {
        if (!active() || !(level instanceof net.minecraft.server.level.ServerLevel world) || world.dimension() != Level.OVERWORLD
                || !dev.ringworld.server.RingWorldServer.periodic(world)) return x;
        try {
            var point = (org.joml.Vector3d)position.invokeExact(pose);
            return dev.ringworld.server.RingWorldServer.geometryFor(world).nearestImageX(x, point.x);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot locate moving frame", failure);
        }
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
