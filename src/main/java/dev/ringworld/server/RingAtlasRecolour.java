package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;

import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/** Optional maintenance pass. Only the owner tick applies colours or advances the cursor. */
final class RingAtlasRecolour {
    private final RingGeometry geometry;
    private final RingAtlasSectionDecoder decoder;
    private final int total;
    private int scanned, changed, skipped, errors;
    private CompletableFuture<ProtoChunk> pending;
    private ChunkPos pendingPos;
    private boolean loadedSinceRead;

    RingAtlasRecolour(ServerLevel world, RingGeometry geometry) {
        this.geometry = geometry;
        this.total = Math.multiplyExact(geometry.circumferenceChunks(), geometry.widthChunks());
        this.decoder = new RingAtlasSectionDecoder(LevelHeightAccessor.create(world.getMinBuildHeight(), world.getHeight()),
                world.registryAccess().registryOrThrow(Registries.BIOME));
    }

    boolean complete() { return scanned == total; }

    String status() {
        return "recolour " + (complete() ? "complete" : "running") + ", " + scanned + "/" + total
                + " chunks checked, " + changed + " changed, " + skipped + " skipped, " + errors + " failed";
    }

    void onLoad(ChunkPos pos) {
        if (pos.equals(pendingPos)) loadedSinceRead = true;
    }

    void tick(ServerLevel world, Predicate<ChunkAccess> apply) {
        if (complete() || (pending != null && !pending.isDone())) return;
        ChunkPos pos = new ChunkPos(scanned % geometry.circumferenceChunks(),
                geometry.minChunkZ() + scanned / geometry.circumferenceChunks());
        try {
            ChunkAccess chunk = world.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null && pending == null) {
                pendingPos = pos;
                loadedSinceRead = false;
                pending = world.getChunkSource().chunkMap.read(pos).thenApplyAsync(
                        tag -> tag.map(nbt -> decoder.decode(pos, nbt)).orElse(null));
                return;
            }
            // A live chunk wins. Never replay an older disk snapshot over a visit or edit.
            if (chunk == null && !loadedSinceRead) chunk = pending.join();
            if (chunk == null) skipped++;
            else if (apply.test(chunk)) changed++;
        } catch (RuntimeException ex) {
            if (errors++ == 0) RingWorldMod.LOGGER.warn("Could not recolour Atlas chunk {}", pos, ex);
        }
        scanned++;
        pending = null;
        pendingPos = null;
        if (complete()) RingWorldMod.LOGGER.info("RingWorld Atlas {}", status());
    }

}
