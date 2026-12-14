package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasRecolourTest {
    private static final RingGeometry RING = new RingGeometry(128, 1024);

    @BeforeAll
    static void bootstrapChunkStatus() {
        // On 26.1.x, constructing a ChunkPos also initializes the status registry.
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void startsTheNextReadWithoutApplyingTwoChunksOrSkippingARowBoundary() {
        var scan = new RingAtlasRecolour.Scan<ChunkPos>(RING);
        var submitted = new ArrayList<ChunkPos>();
        var applied = new ArrayList<ChunkPos>();
        int total = RING.widthChunks() * RING.circumferenceChunks();
        for (int tick = 0; tick <= total + 1; tick++) {
            scan.tick(pos -> null, pos -> {
                assertEquals(applied.size(), submitted.size());
                submitted.add(pos);
                return CompletableFuture.completedFuture(pos);
            }, applied::add);
            assertEquals(Math.min(tick, total), applied.size());
            assertEquals(Math.min(tick + 1, total), submitted.size());
        }
        assertTrue(scan.complete());
        assertEquals(submitted, applied);
        for (int i = 0; i < total; i++) {
            assertEquals(new ChunkPos(i % RING.circumferenceChunks(),
                    RING.minChunkZ() + i / RING.circumferenceChunks()), applied.get(i));
        }
    }

    @Test
    void noOverlapAndNoStaleReplayIfAPlayerVisitsDuringTheNextRead() {
        var scan = new RingAtlasRecolour.Scan<String>(RING);
        var reads = new ArrayList<CompletableFuture<String>>();
        var applied = new ArrayList<String>();
        Function<ChunkPos, CompletableFuture<? extends String>> request = pos -> {
            var next = new CompletableFuture<String>();
            reads.add(next);
            return next;
        };
        scan.tick(pos -> null, request, applied::add);
        scan.tick(pos -> null, request, applied::add);
        assertEquals(1, reads.size());
        reads.getFirst().complete("first");
        scan.tick(pos -> null, request, applied::add);
        assertEquals(2, reads.size());
        scan.onLoad(new ChunkPos(1, RING.minChunkZ()));
        reads.get(1).complete("stale after unload");
        scan.tick(pos -> null, request, applied::add);
        reads.get(2).complete("stale during visit");
        scan.tick(pos -> pos.x() == 2 ? "live" : null, request, applied::add);
        assertEquals(List.of("first", "live"), applied);
        assertTrue(scan.status().contains("3/512 chunks checked, 2 changed, 1 skipped, 0 failed"));
    }

    @Test
    void admissionCanDeferAndAFailedSuccessorBelongsOnlyToItsOwnCoordinate() {
        var scan = new RingAtlasRecolour.Scan<Integer>(RING);
        var applied = new ArrayList<Integer>();
        var attempts = new AtomicInteger();
        Function<ChunkPos, CompletableFuture<? extends Integer>> read = pos -> {
            if (attempts.getAndIncrement() == 0) return null;
            if (pos.x() == 1) throw new IllegalStateException("submission failed");
            if (pos.x() == 2) return CompletableFuture.failedFuture(new IllegalStateException("read failed"));
            return CompletableFuture.completedFuture(pos.x());
        };
        for (int tick = 0; tick < 6; tick++) scan.tick(pos -> null, read, applied::add);
        assertEquals(List.of(0, 3), applied);
        assertTrue(scan.status().contains("4/512 chunks checked, 2 changed, 0 skipped, 2 failed"));
    }
}
