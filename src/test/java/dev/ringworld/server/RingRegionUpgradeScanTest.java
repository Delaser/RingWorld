package dev.ringworld.server;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RingRegionUpgradeScanTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static CompoundTag metadata(int version, boolean blending) {
        var tag = new CompoundTag();
        tag.putInt("DataVersion", version);
        tag.putInt("irrelevant", 123);
        if (blending) tag.put("blending_data", new CompoundTag());
        return tag;
    }

    private static boolean old(CompoundTag tag) {
        assertFalse(tag.contains("irrelevant"));
        return tag.getInt("DataVersion") < Integer.MAX_VALUE || tag.contains("blending_data");
    }

    @Test void boundedOutOfOrderReadsKeepEachVisitorAndItsAbsolutePosition() {
        var pending = new ArrayList<Runnable>();
        var seen = new BitSet();
        var expected = new BitSet();
        var peak = new AtomicInteger();
        var result = RingRegionUpgradeScan.read((pos, visitor) -> {
            int dx = pos.x + 64;
            int dz = pos.z - 96;
            assertTrue(dx >= 0 && dx < 32 && dz >= 0 && dz < 32);
            int i = dz * 32 + dx;
            assertFalse(seen.get(i));
            seen.set(i);
            var done = new CompletableFuture<Void>();
            pending.add(() -> {
                if (i % 7 != 0) {
                    boolean oldVersion = i % 5 == 0;
                    boolean blending = i % 11 == 0;
                    if (oldVersion || blending) expected.set(i);
                    metadata(oldVersion ? 1 : Integer.MAX_VALUE, blending).acceptAsRoot(visitor);
                }
                done.complete(null);
            });
            peak.accumulateAndGet(pending.size(), Math::max);
            if (pending.size() == RingRegionUpgradeScan.WINDOW) {
                while (!pending.isEmpty()) pending.remove(pending.size() - 1).run();
            }
            return done.orTimeout(3, TimeUnit.SECONDS);
        }, -2, 3, RingRegionUpgradeScanTest::old);
        assertEquals(1024, seen.cardinality());
        assertTrue(pending.isEmpty());
        assertEquals(16, peak.get());
        assertEquals(expected, result);
    }

    @Test void synchronousAndAsynchronousFaultsNeverReuseThePreviousSlot() {
        var count = new AtomicInteger();
        var result = RingRegionUpgradeScan.read((pos, visitor) -> {
            int i = count.getAndIncrement();
            if (i == 32) throw new IllegalStateException("test submission");
            if (i == 1022) return CompletableFuture.failedFuture(new IOException("test read"));
            metadata(1, false).acceptAsRoot(visitor);
            return CompletableFuture.completedFuture(null);
        }, 0, 0, RingRegionUpgradeScanTest::old);
        assertEquals(1024, count.get());
        assertEquals(1022, result.cardinality());
        assertFalse(result.get(32));
        assertFalse(result.get(1022));
        assertTrue(result.get(1023));
    }

    @Test void preservesAQueuedReplacementAcrossTheRegionBoundary(@TempDir Path temp) throws IOException {
        try (var worker = new Worker(temp)) {
            ChunkPos west = new ChunkPos(-1, -1);
            ChunkPos east = new ChunkPos(0, -1);
            worker.store(west, metadata(1, false)).join();
            worker.store(east, metadata(1, false)).join();
            // The newer value must be visible whether it is still queued or has reached disk.
            var replacement = worker.store(west, metadata(Integer.MAX_VALUE, false));
            assertTrue(RingRegionUpgradeScan.read(worker, -1, -1, RingRegionUpgradeScanTest::old).isEmpty());
            assertTrue(RingRegionUpgradeScan.read(worker, 0, -1, RingRegionUpgradeScanTest::old).get(31 * 32));
            replacement.join();
        }
    }

    @Test void realRegionMatchesVanillaAtEveryPositionAfterReopen(@TempDir Path temp) throws IOException {
        try (var writer = new Worker(temp)) {
            for (int i : new int[]{0, 1, 31, 32, 246, 247, 931, 1022, 1023}) {
                writer.store(position(i), metadata(i % 2 == 0 ? 1 : Integer.MAX_VALUE, i == 31)).join();
            }
            writer.synchronize(true).join();
        }
        try (var reader = new Worker(temp)) {
            var result = RingRegionUpgradeScan.read(reader, 2, -1, RingRegionUpgradeScanTest::old);
            assertEquals(5, result.cardinality());
            for (int i = 0; i < 1024; ++i) {
                assertEquals(reader.isOldChunkAround(position(i), 0), result.get(i), "local index " + i);
            }
        }
    }

    private static ChunkPos position(int i) {
        return new ChunkPos(64 + i % 32, -32 + i / 32);
    }

    private static final class Worker extends IOWorker {
        Worker(Path root) {
            super(new RegionStorageInfo("review", Level.OVERWORLD, "chunk"), root, true);
        }
    }
}
