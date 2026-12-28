package dev.ringworld.client.chart;

import dev.ringworld.RingWorldMod;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Keep a moving frame's time samples together when a client changes its origin. */
final class ClientBodyHistory {
    private ClientBodyHistory() {}

    static void shift(Level level, RingChartShift shift) {
        if (PhysicsPlotAdapter.active() && Access.INSTANCE != null)
            Access.INSTANCE.translate(level, shift);
    }

    // Only resolved on a client with active moving plots. Each method is
    // resolved by its full signature without scanning unrelated classes.
    private static final class Access {
        private static final Access INSTANCE = bind();
        private final MethodHandle container, bodies, current, previous, render, positions;
        private final MethodHandle interpolator, interpolated, buffer, sample, refresh;
        private boolean disabled;

        private static Class<?> api(String path) throws ClassNotFoundException {
            return Class.forName("dev.ryanhcode.sable." + path, false, Access.class.getClassLoader());
        }

        private static Access bind() {
            try {
                return new Access();
            } catch (ReflectiveOperationException | LinkageError incompatible) {
                RingWorldMod.LOGGER.warn("Moving plot history API unavailable during client rebase", incompatible);
                return null;
            }
        }

        private Access() throws ReflectiveOperationException {
            var lookup = MethodHandles.publicLookup();
            var store = api("api.sublevel.SubLevelContainer");
            var body = api("sublevel.SubLevel");
            var client = api("sublevel.ClientSubLevel");
            var pose = api("companion.math.Pose3dc");
            var history = api("network.client.SubLevelSnapshotInterpolator");
            var snapshot = api("network.client.SubLevelSnapshotInterpolator$Snapshot");
            container = lookup.findStatic(store, "getContainer", MethodType.methodType(store, Level.class));
            bodies = lookup.findVirtual(store, "getAllSubLevels", MethodType.methodType(List.class));
            current = lookup.findVirtual(body, "logicalPose", MethodType.methodType(api("companion.math.Pose3d")));
            previous = lookup.findVirtual(body, "lastPose", MethodType.methodType(pose));
            render = lookup.findVirtual(client, "renderPose", MethodType.methodType(pose));
            positions = lookup.findVirtual(pose, "position", MethodType.methodType(Vector3dc.class));
            interpolator = lookup.findVirtual(client, "getInterpolator", MethodType.methodType(history));
            interpolated = lookup.findVirtual(history, "getInterpolatedPose", MethodType.methodType(pose));
            buffer = lookup.findGetter(history, "buffer", ObjectArrayList.class);
            sample = lookup.findVirtual(snapshot, "pose", MethodType.methodType(pose));
            refresh = lookup.findVirtual(client, "forceUpdateBounds", MethodType.methodType(void.class));
        }

        private void translate(Level level, RingChartShift shift) {
            if (disabled) return;
            try {
                Object store = container.invoke(level);
                if (store == null) return;
                List<?> all = (List<?>) bodies.invoke(store);
                if (all.isEmpty()) return;
                // Two samples can alias the same vector, or contain equal
                // coordinates in different vectors. Identity matters here.
                List<Vector3d> centers = new ArrayList<>();
                var active = new ArrayList<>(all);
                for (Object body : active) {
                    centers.add((Vector3d) positions.invoke(current.invoke(body)));
                    centers.add((Vector3d) positions.invoke(previous.invoke(body)));
                    centers.add((Vector3d) positions.invoke(render.invoke(body)));
                    Object history = interpolator.invoke(body);
                    centers.add((Vector3d) positions.invoke(interpolated.invoke(history)));
                    for (Object entry : (List<?>) buffer.invoke(history))
                        centers.add((Vector3d) positions.invoke(sample.invoke(entry)));
                }
                // Validate all access before mutation. The plot rotation point,
                // orientation and velocities are independent of this translation.
                shift.translateHistory(centers);
                for (Object body : active) refresh.invoke(body);
            } catch (Throwable failure) {
                if (failure instanceof Error error && !(failure instanceof LinkageError)) throw error;
                disabled = true;
                RingWorldMod.LOGGER.warn("Cannot shift client motion history. Further attempts disabled.", failure);
            }
        }
    }
}
