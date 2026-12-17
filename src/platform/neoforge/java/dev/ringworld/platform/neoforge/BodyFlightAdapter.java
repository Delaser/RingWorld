package dev.ringworld.platform.neoforge;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingFlightCeiling;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.List;

/** Sable's public pre-step event and body API. Resolve once, only on the supported optional ABI. */
final class BodyFlightAdapter {
    private final MethodHandle postPhysics, pose, previous, position, orientation, relocate, refresh, rebase;
    private final MethodHandle physics, step, level, container, bodies, bounds, top, handle, valid, velocity, adjust;

    private static Class<?> api(String path) throws ClassNotFoundException {
        return Class.forName("dev.ryanhcode.sable." + path, false, BodyFlightAdapter.class.getClassLoader());
    }

    private static MethodHandle method(Class<?> type, String name, Class<?>... args)
            throws ReflectiveOperationException {
        return MethodHandles.publicLookup().unreflect(type.getMethod(name, args));
    }

    BodyFlightAdapter() throws ReflectiveOperationException {
        var event = api("neoforge.event.ForgeSablePrePhysicsTickEvent").asSubclass(Event.class);
        physics = method(event, "getPhysicsSystem");
        step = method(event, "getTimeStep");
        level = method(physics.type().returnType(), "getLevel");
        container = method(api("api.sublevel.SubLevelContainer"), "getContainer", ServerLevel.class);
        bodies = method(container.type().returnType(), "getAllSubLevels");
        var body = api("sublevel.ServerSubLevel");
        bounds = method(body, "boundingBox");
        top = method(bounds.type().returnType(), "maxY");
        var rigid = api("api.physics.handle.RigidBodyHandle");
        handle = method(rigid, "of", body);
        valid = method(rigid, "isValid");
        velocity = method(rigid, "getLinearVelocity");
        adjust = method(rigid, "addLinearAndAngularVelocity", Vector3dc.class, Vector3dc.class);
        var post = api("neoforge.event.ForgeSablePostPhysicsTickEvent").asSubclass(Event.class);
        postPhysics = method(post, "getPhysicsSystem");
        pose = method(body, "logicalPose");
        previous = method(body, "lastPose");
        var transform = api("companion.math.Pose3d");
        position = method(transform, "position");
        orientation = method(transform, "orientation");
        relocate = method(rigid, "teleport", Vector3dc.class, org.joml.Quaterniondc.class);
        refresh = method(body, "updateBoundingBox");
        rebase = method(body, "forceUpdateGlobalBounds");
        NeoForge.EVENT_BUS.addListener(event, this::beforeStep);
        NeoForge.EVENT_BUS.addListener(post, this::afterStep);
    }

    /** Fold at the physics boundary before the loader uses the centre as a chunk key. */
    private void afterStep(Event event) {
        try {
            ServerLevel world = (ServerLevel)level.invoke(postPhysics.invoke(event));
            if (world.dimension() != Level.OVERWORLD || !RingWorldServer.periodic(world)) return;
            var ring = RingWorldServer.geometryFor(world);
            for (Object body : (List<?>)bodies.invoke(container.invoke(world))) {
                Object current = pose.invoke(body);
                Vector3d p = (Vector3d)position.invoke(current);
                if (!p.isFinite()) continue;
                boolean wrap = p.x < 0 || p.x >= ring.circumferenceBlocks();
                // The physics pipeline has advanced the pose but the cached box can
                // still describe the previous step. Refresh only near the ceiling.
                double drop = 0.0;
                if ((double)top.invoke(bounds.invoke(body)) >= world.getMaxBuildHeight()) {
                    refresh.invoke(body);
                    double rise = p.y - ((Vector3dc)position.invoke(previous.invoke(body))).y();
                    drop = RingFlightCeiling.overshoot(ring, (double)top.invoke(bounds.invoke(body)), rise);
                }
                if (!wrap && drop == 0.0) continue;
                Object rigid = handle.invoke(body);
                if (!(boolean)valid.invoke(rigid)) continue;
                double next = wrap ? ring.wrapX(p.x) : p.x;
                double shift = next - p.x;
                var corrected = new Vector3d(next, p.y - drop, p.z);
                relocate.invoke(rigid, corrected, orientation.invoke(current));
                if (drop > 0) {
                    double vy = ((Vector3dc)velocity.invoke(rigid)).y();
                    if (vy > 0) adjust.invoke(rigid, new Vector3d(0, -vy, 0), new Vector3d());
                }
                if (wrap) ((Vector3d)position.invoke(previous.invoke(body))).x += shift;
                p.set(corrected);
                refresh.invoke(body);
                rebase.invoke(body);
            }
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot wrap a simulated body", failure);
        }
    }

    private void beforeStep(Event event) {
        try {
            ServerLevel world = (ServerLevel)level.invoke(physics.invoke(event));
            if (world.dimension() != Level.OVERWORLD || !RingWorldServer.periodic(world)) return;
            var ring = RingWorldServer.geometryFor(world);
            double seconds = (double)step.invoke(event);
            for (Object body : (List<?>)bodies.invoke(container.invoke(world))) {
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
