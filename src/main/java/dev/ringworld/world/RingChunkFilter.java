package dev.ringworld.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;

/** A bounded periodic view window; generation width does not limit player builds. */
public record RingChunkFilter(ChunkPos center, int logicalCenterX,
                              int viewDistance, int circumferenceChunks,
                              int minChunkZ, int maxChunkZ, boolean toroidal) {
    public RingChunkFilter(ChunkPos logicalCenter, int viewDistance, RingGeometry geometry) {
        this(new ChunkPos(logicalCenter.x, geometry.wrapChunkZ(logicalCenter.z)), logicalCenter.x,
                viewDistance, geometry.circumferenceChunks(),
                geometry.minChunkZ(), geometry.maxChunkZ(), geometry.toroidal());
    }

    public RingChunkFilter(ChunkPos logicalCenter, int viewDistance, int circumferenceChunks,
                           int minChunkZ, int maxChunkZ) {
        this(new ChunkPos(Math.floorMod(logicalCenter.x, circumferenceChunks), logicalCenter.z),
                logicalCenter.x, viewDistance, circumferenceChunks, minChunkZ, maxChunkZ, false);
    }

    /**
     * The first chunk packet can snapshot lighting before edits made during entry have
     * propagated. The client never saw those edits, so it cannot relight them locally.
     * Include existing light deltas in the immediate 3x3 neighbourhood for the first
     * second only. No extra tickets, forced light work or periodic resend.
     */
    public record Watch(RingChunkFilter filter, int joinTick) {
        public boolean arrivalLight(ChunkPos pos, int tick) {
            if (Integer.compareUnsigned(tick - joinTick, 20) >= 0) return false;
            int dx = Math.floorMod(pos.x - filter.center.x, filter.circumferenceChunks);
            return (dx <= 1 || dx == filter.circumferenceChunks - 1)
                    && Math.abs(filter.localZ(pos.z) - filter.center.z) <= 1;
        }
    }

    private int localZ(int z) {
        if (!toroidal) return z;
        int period = maxChunkZ - minChunkZ + 1;
        return center.z + Math.floorMod(z - center.z + period / 2, period) - period / 2;
    }

    public RingChunkFilter {
        if (circumferenceChunks <= 0) throw new IllegalArgumentException("circumferenceChunks must be positive");
        if (minChunkZ > maxChunkZ) throw new IllegalArgumentException("invalid width chunk bounds");
        center = new ChunkPos(Math.floorMod(center.x, circumferenceChunks), center.z);
    }

    /** Bound expedited delivery to the inner seven columns of a granted camera window. */
    public boolean nearCamera(ChunkPos pos) {
        int dx = Math.floorMod(pos.x - center.x, circumferenceChunks);
        return Math.min(dx, circumferenceChunks - dx) <= 3
                && Math.abs(localZ(pos.z) - center.z) <= 3
                && contains(pos.x, pos.z, true);
    }

    public boolean contains(int x, int z, boolean includeEdge) {
        z = localZ(z);
        return isWithinRingDistance(circumferenceChunks, center.x, center.z,
                viewDistance, minChunkZ, maxChunkZ, x, z, includeEdge);
    }

    static boolean isWithinRingDistance(int circumferenceChunks, int centerX, int centerZ,
                                        int viewDistance, int minChunkZ, int maxChunkZ,
                                        int x, int z, boolean includeEdge) {
        int raw = Math.abs(Math.floorMod(centerX, circumferenceChunks) - Math.floorMod(x, circumferenceChunks));
        int dx = Math.min(raw, circumferenceChunks - raw);
        return ChunkMap.isChunkInRange(dx, z, 0, centerZ, viewDistance);
    }

    public void forEach(Consumer<ChunkPos> consumer) {
        LongSet emitted = new LongOpenHashSet();
        int extent = viewDistance + 1;
        for (int dx = -extent; dx <= extent; dx++) {
            int x = Math.floorMod(center.x + dx, circumferenceChunks);
            int firstZ = center.z - extent;
            int lastZ = center.z + extent;
            for (int z = firstZ; z <= lastZ; z++) {
                if (!contains(x, z, true)) continue;
                long packed = ChunkPos.asLong(x, toroidal ? Math.floorMod(z, maxChunkZ + 1) : z);
                if (emitted.add(packed)) consumer.accept(new ChunkPos(packed));
            }
        }
    }

    /** Diffs any two filters without relying on vanilla's flat-cylinder fast path. */
    public static void forEachChanged(RingChunkFilter oldFilter, RingChunkFilter newFilter,
                                      Consumer<ChunkPos> newlyIncluded, Consumer<ChunkPos> justRemoved) {
        if (oldFilter.equals(newFilter)) return;
        if (requiresFullRekey(oldFilter.center.x, newFilter.center.x,
                oldFilter.viewDistance, newFilter.viewDistance,
                oldFilter.circumferenceChunks, newFilter.circumferenceChunks,
                oldFilter.minChunkZ, oldFilter.maxChunkZ, newFilter.minChunkZ, newFilter.maxChunkZ)) {
            oldFilter.forEach(justRemoved);
            newFilter.forEach(newlyIncluded);
            return;
        }
        LongSet oldChunks = collect(oldFilter);
        LongSet newChunks = collect(newFilter);
        for (long packed : oldChunks) {
            if (!newChunks.contains(packed)) justRemoved.accept(new ChunkPos(packed));
        }
        for (long packed : newChunks) {
            if (!oldChunks.contains(packed)) newlyIncluded.accept(new ChunkPos(packed));
        }
    }

    static boolean requiresFullRekey(int oldCenterX, int newCenterX,
                                     int oldViewDistance, int newViewDistance,
                                     int oldCircumference, int newCircumference,
                                     int oldMinChunkZ, int oldMaxChunkZ,
                                     int newMinChunkZ, int newMaxChunkZ) {
        if (oldCircumference != newCircumference) return true;
        if (oldMinChunkZ != newMinChunkZ || oldMaxChunkZ != newMaxChunkZ) return true;
        int rawDistance = Math.abs(newCenterX - oldCenterX);
        int periodicDistance = Math.min(rawDistance, oldCircumference - rawDistance);
        int overlapDiameter = Math.max(oldViewDistance, newViewDistance) * 2 + 2;
        return periodicDistance > overlapDiameter;
    }

    /** Difference of two independent windows. Never fill the space between them. */
    public static void diffWindows(RingChunkFilter oldBody, RingChunkFilter oldCamera,
                                   RingChunkFilter body, RingChunkFilter camera,
                                   Consumer<ChunkPos> add, Consumer<ChunkPos> remove) {
        if (oldCamera == null && camera == null) {
            if (oldBody == null) body.forEach(add);
            else if (body == null) oldBody.forEach(remove);
            else forEachChanged(oldBody, body, add, remove);
            return;
        }
        if (java.util.Objects.equals(oldBody, body) && java.util.Objects.equals(oldCamera, camera)) return;
        LongSet before = windows(oldBody, oldCamera);
        LongSet after = windows(body, camera);
        for (long pos : before) if (!after.contains(pos)) remove.accept(new ChunkPos(pos));
        for (long pos : after) if (!before.contains(pos)) add.accept(new ChunkPos(pos));
    }

    private static LongSet windows(RingChunkFilter body, RingChunkFilter camera) {
        LongSet keys = body == null ? new LongOpenHashSet() : collect(body);
        if (camera != null) camera.forEach(pos -> keys.add(pos.toLong()));
        return keys;
    }

    private static LongSet collect(RingChunkFilter filter) {
        LongSet chunks = new LongOpenHashSet();
        filter.forEach(pos -> chunks.add(pos.toLong()));
        return chunks;
    }
}
