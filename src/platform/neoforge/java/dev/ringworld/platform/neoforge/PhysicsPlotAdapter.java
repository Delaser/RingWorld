package dev.ringworld.platform.neoforge;

import dev.ringworld.world.ExternalChunkSpace;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Optional Sable 2.0.6 and 2.0.7 public API. Never infer plot ownership from a large coordinate. */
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

    static boolean supportsVersion(String version) {
        return version.equals("2.0.6") || version.equals("2.0.7");
    }

    static void register() {
        var mod = ModList.get().getModContainerById("sable");
        if (mod.isEmpty()) return;
        if (!supportsVersion(mod.get().getModInfo().getVersion().toString())) return;
        try {
            Class<?> type = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer", false,
                    PhysicsPlotAdapter.class.getClassLoader());
            var lookup = MethodHandles.publicLookup();
            MethodHandle container = lookup.unreflect(type.getMethod("getContainer", Level.class))
                    .asType(MethodType.methodType(Object.class, Level.class));
            MethodHandle bounds = lookup.unreflect(type.getMethod("inBounds", int.class, int.class))
                    .asType(MethodType.methodType(boolean.class, Object.class, int.class, int.class));
            var pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3d", false,
                    PhysicsPlotAdapter.class.getClassLoader());
            position = lookup.findVirtual(pose, "position", MethodType.methodType(org.joml.Vector3d.class))
                    .asType(MethodType.methodType(org.joml.Vector3d.class, Object.class));
            new BodyFlightAdapter();
            ExternalChunkSpace.register((level, x, z) -> {
                try {
                    Object plots = container.invokeExact(level);
                    return plots != null && (boolean)bounds.invokeExact(plots, x, z);
                } catch (Throwable failure) {
                    throw new IllegalStateException("Cannot resolve external chunk ownership", failure);
                }
            });
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Missing physics plot API", failure);
        }
    }
}
