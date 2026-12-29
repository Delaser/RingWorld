package dev.ringworld.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

/** A bounded periodic view window; generation width does not limit player builds. */
public record RingChunkFilter(ChunkPos center, int logicalCenterX,
                              int viewDistance, int circumferenceChunks,
                              int minChunkZ, int maxChunkZ, boolean toroidal) implements ChunkTrackingView {
    /** Send the selected view centre canonically. Clients choose their nearest image. */
    public static RingChunkFilter forView(ChunkPos selected, int distance, RingGeometry geometry) {
        int canonicalX = RingChunkCoordinates.wrapChunkX(selected.x(), geometry);
        return new RingChunkFilter(selected, canonicalX, distance, geometry.circumferenceChunks(),
                geometry.minChunkZ(), geometry.maxChunkZ(), geometry.toroidal());
    }

    /** Rank pending terrain from the granted window, even while its viewer stays far away. */
    public static ChunkPos sendOrigin(ChunkTrackingView view, ChunkPos fallback) {
        return view instanceof RingChunkFilter ring ? ring.center() : fallback;
    }

    public RingChunkFilter(ChunkPos center, int logicalCenterX, int viewDistance, int circumferenceChunks,
                           int minChunkZ, int maxChunkZ) {
        this(center, logicalCenterX, viewDistance, circumferenceChunks, minChunkZ, maxChunkZ, false);
    }

    public RingChunkFilter(ChunkPos logicalCenter, int viewDistance, RingGeometry geometry) {
        this(logicalCenter, logicalCenter.x(), viewDistance, geometry.circumferenceChunks(),
                geometry.minChunkZ(), geometry.maxChunkZ(), geometry.toroidal());
    }

    public RingChunkFilter(ChunkPos logicalCenter, int viewDistance, int circumferenceChunks,
                           int minChunkZ, int maxChunkZ) {
        this(new ChunkPos(Math.floorMod(logicalCenter.x(), circumferenceChunks), logicalCenter.z()),
                logicalCenter.x(), viewDistance, circumferenceChunks, minChunkZ, maxChunkZ, false);
    }

    public RingChunkFilter {
        if (circumferenceChunks <= 0) throw new IllegalArgumentException("circumferenceChunks must be positive");
        if (minChunkZ > maxChunkZ) throw new IllegalArgumentException("invalid width chunk bounds");
        center = new ChunkPos(Math.floorMod(center.x(), circumferenceChunks), toroidal ? Math.floorMod(center.z(), maxChunkZ + 1) : center.z());
    }

    private int localZ(int z) {
        if (!toroidal) return z;
        int n = maxChunkZ + 1;
        return center.z() + Math.floorMod(z - center.z() + n / 2, n) - n / 2;
    }

    @Override
    public boolean contains(int x, int z, boolean includeEdge) {
        return isWithinRingDistance(circumferenceChunks, center.x(), center.z(),
                viewDistance, minChunkZ, maxChunkZ, x, localZ(z), includeEdge);
    }

    /** Same bounded periodic window, including entities over the exterior void. */
    public boolean containsEntity(int x, int z) {
        return RingChunkTopology.isWithinVanillaDistance(circumferenceChunks,
                center.x(), center.z(), viewDistance, x, localZ(z), true);
    }

    static boolean isWithinRingDistance(int circumferenceChunks, int centerX, int centerZ,
                                        int viewDistance, int minChunkZ, int maxChunkZ,
                                        int x, int z, boolean includeEdge) {
        return RingChunkTopology.isWithinVanillaDistance(
                circumferenceChunks, centerX, centerZ, viewDistance, x, z, includeEdge);
    }

    @Override
    public void forEach(Consumer<ChunkPos> consumer) {
        LongSet emitted = new LongOpenHashSet();
        int extent = viewDistance + 1;
        for (int dx = -extent; dx <= extent; dx++) {
            int x = Math.floorMod(center.x() + dx, circumferenceChunks);
            int firstZ = center.z() - extent;
            int lastZ = center.z() + extent;
            for (int z = firstZ; z <= lastZ; z++) {
                if (!contains(x, z)) continue;
                long packed = ChunkPos.pack(x, toroidal ? Math.floorMod(z, maxChunkZ + 1) : z);
                if (emitted.add(packed)) consumer.accept(ChunkPos.unpack(packed));
            }
        }
    }

    /** Diffs any two filters without relying on vanilla's flat-cylinder fast path. */
    public static void forEachChanged(ChunkTrackingView oldFilter, ChunkTrackingView newFilter,
                                      Consumer<ChunkPos> newlyIncluded, Consumer<ChunkPos> justRemoved) {
        if (oldFilter.equals(newFilter)) return;
        if (oldFilter instanceof RingChunkFilter oldRing && newFilter instanceof RingChunkFilter newRing) {
            if (requiresFullRekey(oldRing.center.x(), newRing.center.x(),
                    oldRing.viewDistance, newRing.viewDistance,
                    oldRing.circumferenceChunks, newRing.circumferenceChunks,
                    oldRing.minChunkZ, oldRing.maxChunkZ,
                    newRing.minChunkZ, newRing.maxChunkZ)) {
                // An intentional long teleport needs a full chart re-key.
                // A natural C-1 -> 0 seam step has periodic distance one and
                // must remain an incremental window update.
                oldFilter.forEach(justRemoved);
                newFilter.forEach(newlyIncluded);
                return;
            }
        }
        LongSet oldChunks = collect(oldFilter);
        LongSet newChunks = collect(newFilter);
        for (long packed : oldChunks) {
            if (!newChunks.contains(packed)) justRemoved.accept(ChunkPos.unpack(packed));
        }
        for (long packed : newChunks) {
            if (!oldChunks.contains(packed)) newlyIncluded.accept(ChunkPos.unpack(packed));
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

    private static LongSet collect(ChunkTrackingView filter) {
        LongSet chunks = new LongOpenHashSet();
        filter.forEach(pos -> chunks.add(pos.pack()));
        return chunks;
    }
}
