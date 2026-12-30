package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.AtlasPregenerationOptions;
import dev.ringworld.world.RingGeometry;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;

/** Optional maintenance pass. Only the owner tick applies colours or advances the cursor. */
final class RingAtlasRecolour {
    private final LevelHeightAccessor height;
    private final PalettedContainerFactory palettes;
    private final Scan<ChunkAccess> scan;

    RingAtlasRecolour(ServerLevel world, RingGeometry geometry) {
        this.scan = new Scan<>(geometry);
        this.height = LevelHeightAccessor.create(world.getMinY(), world.getHeight());
        this.palettes = world.palettedContainerFactory();
    }

    boolean complete() { return scan.complete(); }
    String status() { return scan.status(); }
    void onLoad(ChunkPos pos) { scan.onLoad(pos); }

    void tick(ServerLevel world, Predicate<ChunkAccess> apply) {
        var source = world.getChunkSource();
        scan.tick(pos -> source.getChunkNow(pos.x(), pos.z()), pos -> {
            if (source.getPendingTasksCount() >= AtlasPregenerationOptions.DEFAULT_PENDING_TASK_SOFT_LIMIT)
                return null;
            return source.chunkMap.read(pos).thenApplyAsync(tag -> tag.map(nbt -> decode(pos, nbt)).orElse(null));
        }, apply);
    }

    /** At most one detached read and one applied result per tick. The next
     * request can use the time between ticks immediately after consumption.
     * Live values and the callbacks that look them up are never retained. */
    static final class Scan<T> {
        private final RingGeometry geometry;
        private final int total;
        private int scanned, changed, skipped, errors;
        private ChunkPos pos;
        private CompletableFuture<? extends T> pending;
        private boolean loadedSinceRead;

        Scan(RingGeometry geometry) {
            this.geometry = geometry;
            total = Math.multiplyExact(geometry.circumferenceChunks(), geometry.widthChunks());
            pos = position();
        }

        private ChunkPos position() {
            return new ChunkPos(scanned % geometry.circumferenceChunks(),
                    geometry.minChunkZ() + scanned / geometry.circumferenceChunks());
        }

        boolean complete() { return scanned == total; }

        String status() {
            return "recolour " + (complete() ? "complete" : "running") + ", " + scanned + "/" + total
                    + " chunks checked, " + changed + " changed, " + skipped + " skipped, " + errors + " failed";
        }

        void onLoad(ChunkPos loaded) {
            if (loaded.equals(pos)) loadedSinceRead = true;
        }

        void tick(Function<ChunkPos, T> live, Function<ChunkPos, CompletableFuture<? extends T>> read,
                  Predicate<T> apply) {
            if (complete() || (pending != null && !pending.isDone())) return;
            boolean consumedRead = pending != null;
            try {
                T chunk = live.apply(pos);
                if (chunk == null && pending == null) {
                    loadedSinceRead = false;
                    pending = read.apply(pos); // null defers admission under player pressure
                    return;
                }
                // A live chunk wins. Never replay a disk snapshot over a visit or edit.
                if (chunk == null && !loadedSinceRead) chunk = pending.join();
                if (chunk == null) skipped++;
                else if (apply.test(chunk)) changed++;
            } catch (RuntimeException ex) {
                if (errors++ == 0) RingWorldMod.LOGGER.warn("Could not recolour Atlas chunk {}", pos, ex);
            }
            scanned++;
            pending = null;
            if (complete()) {
                RingWorldMod.LOGGER.info("RingWorld Atlas {}", status());
                return;
            }
            pos = position();
            if (!consumedRead) return;
            loadedSinceRead = false;
            try {
                if (live.apply(pos) == null) pending = read.apply(pos);
            } catch (RuntimeException ex) {
                // Attribute a failed submission to its own coordinate next tick.
                pending = CompletableFuture.failedFuture(ex);
            }
        }
    }

    /** Detached sections only. No chunk tickets, level registration, POI, block entities or lighting. */
    private ProtoChunk decode(ChunkPos pos, CompoundTag nbt) {
        if (nbt.getIntOr("DataVersion", -1) != SharedConstants.getCurrentVersion().dataVersion().version()
                || nbt.getIntOr("xPos", Integer.MIN_VALUE) != pos.x()
                || nbt.getIntOr("zPos", Integer.MIN_VALUE) != pos.z()
                || SerializableChunkData.getChunkStatusFromTag(nbt) != ChunkStatus.FULL) return null;
        var data = SerializableChunkData.parse(height, palettes, nbt);
        if (data == null) return null;
        var heights = data.heightmaps().get(Heightmap.Types.WORLD_SURFACE);
        if (heights == null) return null;
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, palettes, null);
        for (var section : data.sectionData()) {
            int index = height.getSectionIndexFromSectionY(section.y());
            if (index >= 0 && index < height.getSectionsCount() && section.chunkSection() != null)
                chunk.getSections()[index] = section.chunkSection();
        }
        chunk.setHeightmap(Heightmap.Types.WORLD_SURFACE, heights);
        chunk.setPersistedStatus(ChunkStatus.FULL);
        return chunk;
    }
}
