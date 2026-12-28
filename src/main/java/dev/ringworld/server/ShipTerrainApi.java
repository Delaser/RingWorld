package dev.ringworld.server;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3ic;

/** Optional VS physics API. Resolve only these descriptors on a dedicated server. */
final class ShipTerrainApi {
    final MethodHandle world, dimension, loaded, shipDimension, bounds, minX, minZ, maxX, maxZ;
    final MethodHandle core, empty, dense, delete, submit;

    static ShipTerrainApi find() {
        Class<?> api;
        try {
            api = type("org.valkyrienskies.mod.common.VSGameUtilsKt");
        } catch (ClassNotFoundException absent) {
            return null;
        }
        try {
            return new ShipTerrainApi(api);
        } catch (ReflectiveOperationException incompatible) {
            dev.ringworld.RingWorldMod.LOGGER.warn("Unsupported VS collision API, skipping terrain images", incompatible);
            return null;
        }
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, ShipTerrainApi.class.getClassLoader());
    }

    private ShipTerrainApi(Class<?> api) throws ReflectiveOperationException {
        var lookup = MethodHandles.publicLookup();
        var provider = type("org.valkyrienskies.mod.common.ValkyrienSkiesMod");
        var ship = type("org.valkyrienskies.core.api.ships.Ship");
        var box = type("org.joml.primitives.AABBdc");
        String base = "org.valkyrienskies.core.internal.";
        var server = type(base + "world.VsiServerShipWorld");
        var space = type(base + "world.VsiShipWorld");
        var query = type(base + "ships.VsiQueryableShipData");
        var update = type(base + "world.chunks.VsiTerrainUpdate");
        var factory = type(base + "VsiCore");
        world = lookup.findStatic(api, "getShipObjectWorld", MethodType.methodType(server, ServerLevel.class));
        dimension = lookup.findStatic(api, "getDimensionId", MethodType.methodType(String.class, Level.class));
        loaded = lookup.findVirtual(space, "getLoadedShips", MethodType.methodType(query));
        shipDimension = lookup.findVirtual(ship, "getChunkClaimDimension", MethodType.methodType(String.class));
        bounds = lookup.findVirtual(ship, "getWorldAABB", MethodType.methodType(box));
        minX = lookup.findVirtual(box, "minX", MethodType.methodType(double.class));
        minZ = lookup.findVirtual(box, "minZ", MethodType.methodType(double.class));
        maxX = lookup.findVirtual(box, "maxX", MethodType.methodType(double.class));
        maxZ = lookup.findVirtual(box, "maxZ", MethodType.methodType(double.class));
        core = lookup.findStatic(provider, "getVsCore", MethodType.methodType(factory));
        empty = lookup.findVirtual(factory, "newEmptyVoxelShapeUpdate",
                MethodType.methodType(update, int.class, int.class, int.class, boolean.class));
        dense = lookup.findStatic(api, "toDenseVoxelUpdate",
                MethodType.methodType(update, LevelChunkSection.class, Vector3ic.class));
        delete = lookup.findVirtual(factory, "newDeleteTerrainUpdate",
                MethodType.methodType(update, int.class, int.class, int.class));
        submit = lookup.findVirtual(space, "addTerrainUpdates",
                MethodType.methodType(void.class, String.class, List.class));
    }
}
