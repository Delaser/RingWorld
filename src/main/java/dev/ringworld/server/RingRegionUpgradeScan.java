package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.chunk.storage.IOWorker;

import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * Read upgrade metadata through the original storage queue. A scan followed
 * immediately by a join lets a synchronous region write get in front of every
 * one of 1,024 reads. Keep a small window in flight. The background task alone
 * classifies completed visitors and owns the bit set.
 */
public final class RingRegionUpgradeScan {
    static final int WINDOW = 16;
    private static final int SIDE = 32;
    private static final int COUNT = SIDE * SIDE;
    private static final FieldSelector VERSION = new FieldSelector(IntTag.TYPE, "DataVersion");
    private static final FieldSelector BLENDING = new FieldSelector(CompoundTag.TYPE, "blending_data");

    private RingRegionUpgradeScan() { }

    public interface Control {
        void ringworld$enableRegionReads();
    }

    /** Called only for the loaded Overworld's chunk storage. Leave custom storage alone. */
    static void enable(ChunkScanAccess scanner) {
        if (scanner instanceof Control control && scanner.getClass() == IOWorker.class) {
            control.ringworld$enableRegionReads();
        }
    }

    public static BitSet read(ChunkScanAccess scanner, int regionX, int regionZ, Predicate<CompoundTag> isOld) {
        boolean trace = Boolean.getBoolean("ringworld.atlasCaptureTimings");
        long start = trace ? System.nanoTime() : 0;
        ChunkPos origin = ChunkPos.minFromRegion(regionX, regionZ);
        BitSet old = new BitSet(COUNT);
        Read[] pending = new Read[WINDOW];
        for (int i = 0; i < COUNT + WINDOW; i++) {
            int slot = i % WINDOW;
            Read read = pending[slot];
            if (read != null && read.isOld(isOld)) old.set(i - WINDOW);
            if (i >= COUNT) continue;
            ChunkPos pos = new ChunkPos(origin.x() + i % SIDE, origin.z() + i / SIDE);
            CollectFields fields = new CollectFields(VERSION, BLENDING);
            try {
                pending[slot] = new Read(pos, fields, scanner.scanChunk(pos, fields));
            } catch (RuntimeException failure) {
                pending[slot] = null;
                RingWorldMod.LOGGER.warn("Failed to scan chunk {}", pos, failure);
            }
        }
        if (trace) RingWorldMod.LOGGER.info("RingWorld region scan x={} z={} old={} elapsedMs={}",
                regionX, regionZ, old.cardinality(), (System.nanoTime() - start) / 1e6);
        return old;
    }

    private record Read(ChunkPos pos, CollectFields fields, CompletableFuture<Void> done) {
        boolean isOld(Predicate<CompoundTag> isOld) {
            try {
                done.join();
            } catch (RuntimeException failure) {
                RingWorldMod.LOGGER.warn("Failed to scan chunk {}", pos, failure);
                return false;
            }
            return fields.getResult() instanceof CompoundTag tag && isOld.test(tag);
        }
    }
}
