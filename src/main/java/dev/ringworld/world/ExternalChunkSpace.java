package dev.ringworld.world;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.lang.invoke.MethodHandle;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Keep private ship chunks in their provider's coordinate space. */
public final class ExternalChunkSpace {
    private ExternalChunkSpace() {}

    interface Provider {
        boolean owns(Level level, int x, int z);
    }

    private static final class OptionalApi {
        static final Provider OWNER = bind(false);
        static final Provider YARD = bind(true);
    }

    // These are view conversions only. Never use a transformed point for saving or ticket ownership.
    private static final class Transforms {
        static final MethodHandle POINT = lookup("toWorldCoordinates", Vec3.class);
        static final MethodHandle BOX = lookup("transformAabbToWorld", AABB.class);

        static MethodHandle lookup(String name, Class<?> type) {
            try {
                var api = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt", false,
                        ExternalChunkSpace.class.getClassLoader());
                return MethodHandles.publicLookup().findStatic(api, name, MethodType.methodType(type, Level.class, type));
            } catch (ReflectiveOperationException unavailable) {
                return null;
            }
        }
    }

    public static Vec3 physicalPoint(Level level, RingGeometry ring, Vec3 point) {
        if (!owns(level, ring, net.minecraft.core.BlockPos.containing(point)) || Transforms.POINT == null)
            return point;
        try {
            return (Vec3) Transforms.POINT.invokeExact(level, point);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot resolve ship interaction position", failure);
        }
    }

    public static AABB physicalBounds(Level level, RingGeometry ring, AABB bounds) {
        if (!owns(level, ring, net.minecraft.core.BlockPos.containing(bounds.getCenter())) || Transforms.BOX == null)
            return bounds;
        try {
            return (AABB) Transforms.BOX.invokeExact(level, bounds);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot resolve ship collision bounds", failure);
        }
    }

    private static Provider bind(boolean yard) {
        Class<?> api;
        try {
            api = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt", false,
                    ExternalChunkSpace.class.getClassLoader());
        } catch (ClassNotFoundException absent) {
            return null;
        }
        try {
            if (yard) return bindYard(api);
            Class<?> ship = Class.forName("org.valkyrienskies.core.api.ships.Ship", false, api.getClassLoader());
            return bind(api, ship);
        } catch (ClassNotFoundException missingShip) {
            throw new IllegalStateException("Missing ship ownership type", missingShip);
        }
    }

    // A ship can disappear before its tickets and neighbours finish unloading.
    // Only the scheduling graph uses the stable, dimension-specific reservation.
    static Provider bindYard(Class<?> api) {
        try {
            var yard = MethodHandles.publicLookup().findStatic(api, "isChunkInShipyard",
                    MethodType.methodType(boolean.class, Level.class, int.class, int.class));
            return (level, x, z) -> {
                try {
                    return (boolean) yard.invokeExact(level, x, z);
                } catch (Throwable failure) {
                    throw new IllegalStateException("Cannot resolve shipyard reservation", failure);
                }
            };
        } catch (ReflectiveOperationException incompatible) {
            throw new IllegalStateException("Incompatible shipyard API", incompatible);
        }
    }

    public static boolean reservedForScheduling(Level level, RingGeometry ring, int x, int z) {
        if (level == null || !outsidePlayableArea(ring, x, z)) return false;
        Provider yard = OptionalApi.YARD;
        return yard != null && yard.owns(level, x, z);
    }

    static Provider bind(Class<?> api, Class<?> ship) {
        try {
            // Resolve one descriptor only. Enumerating all helpers links client-only types on a dedicated server.
            var owner = MethodHandles.publicLookup().findStatic(api, "getShipManagingPos",
                    MethodType.methodType(ship, Level.class, int.class, int.class))
                    .asType(MethodType.methodType(Object.class, Level.class, int.class, int.class));
            return (level, x, z) -> {
                try {
                    return (Object) owner.invokeExact(level, x, z) != null;
                } catch (Throwable failure) {
                    throw new IllegalStateException("Cannot resolve ship chunk ownership", failure);
                }
            };
        } catch (ReflectiveOperationException incompatible) {
            throw new IllegalStateException("Incompatible ship ownership API", incompatible);
        }
    }

    public static boolean owns(Level level, RingGeometry ring, net.minecraft.core.BlockPos pos) {
        return owns(level, ring, pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean owns(Level level, RingGeometry ring, int x, int z) {
        if (level == null || !outsidePlayableArea(ring, x, z)) return false;
        Provider owner = OptionalApi.OWNER;
        return owner != null && owner.owns(level, x, z);
    }

    static boolean outsidePlayableArea(RingGeometry ring, int x, int z) {
        if (!ring.toroidal()) return !ring.isInsideWidth(z * 16.0 + 8.0);
        return x < 0 || x >= ring.circumferenceChunks() || z < 0 || z >= ring.widthBlocks() / 16;
    }
}
