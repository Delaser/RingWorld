package dev.ringworld.compat.physics;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingFlightCeiling;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collection;
import java.util.List;

/** Sable's public pre-step event and body API. Resolve once, only on the supported optional ABI. */
public final class BodyFlightAdapter {
    private final MethodHandle pose, previous, position, orientation, relocate, refresh, rebase;
    private final MethodHandle level, container, bodies, bounds, top, handle, valid, velocity, adjust;

    public static Class<?> api(String path) throws ClassNotFoundException {
        return Class.forName("dev.ryanhcode.sable." + path, false, BodyFlightAdapter.class.getClassLoader());
    }

    // Looking up a method by name and arguments through reflection links unrelated
    // signatures too. Some reference ClientLevel even on dedicated servers.
    private static MethodHandle method(Class<?> type, String name, Class<?> result, Class<?>... args)
            throws ReflectiveOperationException {
        return MethodHandles.publicLookup().findVirtual(type, name, MethodType.methodType(result, args));
    }

    /** Public getters can expose the interface or a covariant implementation. */
    static MethodHandle getter(Class<?> type, String name, Class<?> preferred, Class<?>... alternatives)
            throws ReflectiveOperationException {
        try {
            return method(type, name, preferred);
        } catch (NoSuchMethodException absent) {
            for (Class<?> alternative : alternatives) {
                try {
                    return method(type, name, alternative);
                } catch (NoSuchMethodException next) {
                    absent.addSuppressed(next);
                }
            }
            throw absent;
        }
    }

    BodyFlightAdapter() throws ReflectiveOperationException {
        var lookup = MethodHandles.publicLookup();
        var plots = api("api.sublevel.SubLevelContainer");
        var body = api("sublevel.ServerSubLevel");
        var rigid = api("api.physics.handle.RigidBodyHandle");
        var transform = api("companion.math.Pose3d");
        level = method(api("sublevel.system.SubLevelPhysicsSystem"), "getLevel", ServerLevel.class);
        container = lookup.findStatic(plots, "getContainer", MethodType.methodType(plots, Level.class));
        bodies = getter(plots, "getAllSubLevels", List.class, Collection.class, Iterable.class);
        bounds = method(body, "boundingBox", api("companion.math.BoundingBox3dc"));
        top = method(bounds.type().returnType(), "maxY", double.class);
        handle = lookup.findStatic(rigid, "of", MethodType.methodType(rigid, body));
        valid = method(rigid, "isValid", boolean.class);
        velocity = getter(rigid, "getLinearVelocity", Vector3dc.class, Vector3d.class);
        adjust = method(rigid, "addLinearAndAngularVelocity", void.class, Vector3dc.class, Vector3dc.class);
        pose = method(body, "logicalPose", transform);
        previous = getter(body, "lastPose", api("companion.math.Pose3dc"), transform);
        position = method(transform, "position", Vector3d.class);
        orientation = getter(transform, "orientation", org.joml.Quaterniondc.class, org.joml.Quaterniond.class);
        relocate = method(rigid, "teleport", void.class, Vector3dc.class, org.joml.Quaterniondc.class);
        refresh = method(body, "updateBoundingBox", void.class);
        rebase = method(body, "forceUpdateGlobalBounds", void.class);
    }

    /** Fold at the physics boundary before the loader uses the centre as a chunk key. */
    public void afterStep(Object system, double seconds) {
        try {
            ServerLevel world = (ServerLevel)level.invoke(system);
            if (!RingWorldServer.periodic(world)) return;
            var ring = RingWorldServer.geometryFor(world);
            for (Object body : (Iterable<?>)bodies.invoke(container.invoke(world))) {
                Object current = pose.invoke(body);
                Vector3d p = (Vector3d)position.invoke(current);
                if (!p.isFinite()) continue;
                boolean wrap = ring.needsCanonicalWrap(p.x)
                        || ring.toroidal() && (p.z < 0 || p.z >= ring.widthBlocks());
                // The physics pipeline has advanced the pose but the cached box can
                // still describe the previous step. Refresh only near the ceiling.
                double drop = 0.0;
                if (!ring.toroidal() && (double)top.invoke(bounds.invoke(body)) >= world.getMaxBuildHeight()) {
                    refresh.invoke(body);
                    double rise = p.y - ((Vector3dc)position.invoke(previous.invoke(body))).y();
                    drop = RingFlightCeiling.overshoot(ring, (double)top.invoke(bounds.invoke(body)), rise);
                }
                if (!wrap && drop == 0.0) continue;
                Object rigid = handle.invoke(body);
                if (!(boolean)valid.invoke(rigid)) continue;
                var corrected = new Vector3d(ring.wrapX(p.x), p.y - drop, ring.wrapZ(p.z));
                double dx = corrected.x - p.x;
                double dz = corrected.z - p.z;
                relocate.invoke(rigid, corrected, orientation.invoke(current));
                if (drop > 0) {
                    double vy = ((Vector3dc)velocity.invoke(rigid)).y();
                    if (vy > 0) adjust.invoke(rigid, new Vector3d(0, -vy, 0), new Vector3d());
                }
                if (wrap) ((Vector3d)position.invoke(previous.invoke(body))).add(dx, 0, dz);
                p.set(corrected);
                refresh.invoke(body);
                rebase.invoke(body);
            }
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot wrap a simulated body", failure);
        }
    }

    public void beforeStep(Object system, double seconds) {
        try {
            ServerLevel world = (ServerLevel)level.invoke(system);
            if (world.dimension() != Level.OVERWORLD || !RingWorldServer.periodic(world)) return;
            var ring = RingWorldServer.geometryFor(world);
            for (Object body : (Iterable<?>)bodies.invoke(container.invoke(world))) {
                double highest = (double)top.invoke(bounds.invoke(body));
                // No handle allocation in the ordinary buildable volume.
                if (highest < world.getMaxBuildHeight()) continue;
                Object rigid = handle.invoke(body);
                if (!(boolean)valid.invoke(rigid)) continue;
                double vy = ((Vector3dc)velocity.invoke(rigid)).y();
                double delta = RingFlightCeiling.correction(ring, highest, vy, seconds);
                if (delta < 0) adjust.invoke(rigid, new Vector3d(0, delta, 0), new Vector3d());
            }
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot apply the ring flight ceiling", failure);
        }
    }
}
