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
import java.lang.invoke.MethodType;
import java.lang.reflect.Modifier;

/** Sable's public pre-step event and body API. Resolve once, only on the supported optional ABI. */
final class BodyFlightAdapter {
    private final Class<? extends Event> event, post;
    private final MethodHandle postPhysics, pose, previous, position, orientation, relocate, refresh, rebase;
    private final MethodHandle physics, step, level, container, bodies, bounds, top, handle, valid, velocity, adjust;

    private static Class<?> api(String path) throws ClassNotFoundException {
        return Class.forName("dev.ryanhcode.sable." + path, false, BodyFlightAdapter.class.getClassLoader());
    }

    private static MethodHandle method(Class<?> type, String name, Class<?> result, Class<?>... args)
            throws ReflectiveOperationException {
        var method = type.getMethod(name, args);
        if (Modifier.isStatic(method.getModifiers()) || !result.isAssignableFrom(method.getReturnType())) {
            throw new NoSuchMethodException("Unexpected Sable method signature " + method);
        }
        return MethodHandles.publicLookup().unreflect(method);
    }

    BodyFlightAdapter() throws ReflectiveOperationException {
        event = api("neoforge.event.ForgeSablePrePhysicsTickEvent").asSubclass(Event.class);
        post = api("neoforge.event.ForgeSablePostPhysicsTickEvent").asSubclass(Event.class);
        var lookup = MethodHandles.publicLookup();
        var plots = api("api.sublevel.SubLevelContainer");
        var body = api("sublevel.ServerSubLevel");
        var rigid = api("api.physics.handle.RigidBodyHandle");
        var transform = api("companion.math.Pose3d");
        physics = method(event, "getPhysicsSystem", Object.class);
        postPhysics = method(post, "getPhysicsSystem", physics.type().returnType());
        step = method(event, "getTimeStep", double.class);
        level = method(physics.type().returnType(), "getLevel", ServerLevel.class);
        container = lookup.findStatic(plots, "getContainer", MethodType.methodType(plots, Level.class));
        bodies = method(plots, "getAllSubLevels", Iterable.class);
        bounds = method(body, "boundingBox", Object.class);
        top = method(bounds.type().returnType(), "maxY", double.class);
        handle = lookup.findStatic(rigid, "of", MethodType.methodType(rigid, body));
        valid = method(rigid, "isValid", boolean.class);
        velocity = method(rigid, "getLinearVelocity", Vector3dc.class);
        adjust = method(rigid, "addLinearAndAngularVelocity", void.class, Vector3dc.class, Vector3dc.class);
        pose = method(body, "logicalPose", transform);
        previous = method(body, "lastPose", api("companion.math.Pose3dc"));
        position = method(transform, "position", Vector3d.class);
        orientation = method(transform, "orientation", org.joml.Quaterniondc.class);
        relocate = method(rigid, "teleport", void.class, Vector3dc.class, org.joml.Quaterniondc.class);
        refresh = method(body, "updateBoundingBox", void.class);
        rebase = method(body, "forceUpdateGlobalBounds", void.class);
    }

    /** Install neither listener until both sides of the step have been resolved. */
    void register() {
        NeoForge.EVENT_BUS.addListener(event, this::beforeStep);
        NeoForge.EVENT_BUS.addListener(post, this::afterStep);
    }

    /** Fold at the physics boundary before the loader uses the centre as a chunk key. */
    private void afterStep(Event event) {
        try {
            ServerLevel world = (ServerLevel)level.invoke(postPhysics.invoke(event));
            if (world.dimension() != Level.OVERWORLD || !RingWorldServer.periodic(world)) return;
            var ring = RingWorldServer.geometryFor(world);
            for (Object body : (Iterable<?>)bodies.invoke(container.invoke(world))) {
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
