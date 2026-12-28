package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * VS freezes a body when neighbouring physics terrain is missing. Supply only
 * collision samples, never a Minecraft chunk, ticket, block entity or Atlas key.
 * Server thread only. Each alias is shared by all nearby loaded bodies.
 */
public final class ShipCollisionTerrain {
    private static final Map<ServerLevel, ShipCollisionTerrain> STATES = new WeakHashMap<>();
    private static final ShipTerrainApi API = ShipTerrainApi.find();
    private final Map<Long, WeakReference<LevelChunk>> published = new HashMap<>();
    private final Map<Long, BitSet> dirty = new HashMap<>();

    private ShipCollisionTerrain() {}

    public static void changed(ServerLevel level, LevelChunk chunk, BlockPos pos) {
        if (API == null) return;
        var state = STATES.get(level);
        if (state == null || state.published.isEmpty()) return;
        int section = chunk.getSectionIndex(pos.getY());
        if (section >= 0 && section < chunk.getSectionsCount())
            state.dirty.computeIfAbsent(chunk.getPos().toLong(), key -> new BitSet()).set(section);
    }

    public static void unload(ServerLevel level) {
        STATES.remove(level);
    }

    static void tick(ServerLevel level, RingGeometry ring) {
        if (API == null) return;
        try {
            STATES.computeIfAbsent(level, key -> new ShipCollisionTerrain()).refresh(level, ring);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot synchronize ship collision samples", failure);
        }
    }

    // VS tests a neighbourhood, not just the occupied cells. The outer column
    // also covers a ship moving between consecutive server physics updates.
    static void collect(Set<Long> needed, RingGeometry ring,
                        double minX, double minZ, double maxX, double maxZ) {
        if (!Double.isFinite(minX) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxZ)
                || minX > maxX || minZ > maxZ) return;
        int x0 = ((int) Math.floor(minX) >> 4) - 2;
        int z0 = ((int) Math.floor(minZ) >> 4) - 2;
        int x1 = ((int) Math.floor(maxX) >> 4) + 2;
        int z1 = ((int) Math.floor(maxZ) >> 4) + 2;
        int period = ring.circumferenceChunks();
        int width = ring.widthBlocks() / 16;
        // A shipyard or an uninitialized body is never a physics destination.
        // Limit this to images adjoining the finite playable chart.
        x0 = Math.max(-period, x0);
        x1 = Math.min(2 * period - 1, x1);
        z0 = Math.max(ring.toroidal() ? -width : -width / 2, z0);
        z1 = Math.min(ring.toroidal() ? 2 * width - 1 : width / 2 - 1, z1);
        if (x0 >= 0 && x1 < period && (!ring.toroidal() || z0 >= 0 && z1 < width)) return;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (x < 0 || x >= period || ring.wrapChunkZ(z) != z)
                    needed.add(ChunkPos.asLong(x, z));
            }
        }
    }

    private void refresh(ServerLevel level, RingGeometry ring) throws Throwable {
        Object world = API.world.invoke(level);
        String dimension = (String) API.dimension.invoke(level);
        Set<Long> needed = new HashSet<>();
        for (Object ship : (Iterable<?>) API.loaded.invoke(world)) {
            if (!dimension.equals(API.shipDimension.invoke(ship))) continue;
            Object box = API.bounds.invoke(ship);
            if (box != null) collect(needed, ring, (double) API.minX.invoke(box), (double) API.minZ.invoke(box),
                    (double) API.maxX.invoke(box), (double) API.maxZ.invoke(box));
        }
        if (needed.isEmpty() && published.isEmpty()) return;
        Object core = API.core.invoke();
        List<Object> updates = new ArrayList<>();
        for (var it = needed.iterator(); it.hasNext();) {
            long key = it.next();
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            var chunk = level.getChunkSource().getChunkNow(
                    Math.floorMod(x, ring.circumferenceChunks()), ring.wrapChunkZ(z));
            if (chunk == null) {
                it.remove();
                continue;
            }
            var previous = published.get(key);
            boolean full = previous == null || previous.get() != chunk;
            var changed = dirty.get(chunk.getPos().toLong());
            if (!full && changed == null) continue;
            var sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (!full && !changed.get(i)) continue;
                int y = chunk.getSectionYFromSectionIndex(i);
                updates.add(sections[i].hasOnlyAir()
                        ? API.empty.invoke(core, x, y, z, true)
                        : API.dense.invoke(sections[i], new org.joml.Vector3i(x, y, z)));
            }
            if (full) published.put(key, new WeakReference<>(chunk));
        }
        for (var it = published.keySet().iterator(); it.hasNext();) {
            long key = it.next();
            if (needed.contains(key)) continue;
            for (int y = level.getMinSection(); y < level.getMaxSection(); y++)
                updates.add(API.delete.invoke(core, ChunkPos.getX(key), y, ChunkPos.getZ(key)));
            it.remove();
        }
        dirty.clear();
        if (!updates.isEmpty()) API.submit.invoke(world, dimension, updates);
    }
}
