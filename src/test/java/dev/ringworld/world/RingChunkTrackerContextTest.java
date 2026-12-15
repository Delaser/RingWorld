package dev.ringworld.world;

import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingChunkTrackerContextTest {
    @Test void withdrawalOutsideThePropagationPassUsesTheSameNeighboursAtBothSeamEdges() {
        var ring = new RingGeometry(128, 2048);
        var tracker = new RingChunkLevelContext.Tracker();
        RingChunkLevelContext.run(ring, () -> {
            tracker.onPropagation();
            return true;
        });
        assertNull(RingChunkLevelContext.activeGeometry());
        assertSame(ring, tracker.geometry());
        assertEquals(127, Math.floorMod(-1, tracker.geometry().circumferenceChunks()));
        assertEquals(0, Math.floorMod(128, tracker.geometry().circumferenceChunks()));
        assertEquals(-1, tracker.geometry().wrapChunkZ(-1));
    }

    @Test void nestedManagersAndExceptionsDoNotChangeAnExistingTracker() {
        var torus = new RingGeometry(128, 2048).netherTorus();
        var nether = new RingChunkLevelContext.Tracker();
        var ordinary = new RingChunkLevelContext.Tracker();
        RingChunkLevelContext.run(torus, () -> {
            nether.onPropagation();
            assertThrows(IllegalStateException.class, () -> RingChunkLevelContext.run(null, () -> {
                ordinary.onPropagation();
                assertNull(ordinary.geometry());
                assertSame(torus, nether.geometry());
                throw new IllegalStateException();
            }));
            assertSame(torus, RingChunkLevelContext.activeGeometry());
            ordinary.onPropagation();
            assertNull(ordinary.geometry());
            return true;
        });
        assertNull(RingChunkLevelContext.activeGeometry());
        assertEquals(torus.widthBlocks() / 16 - 1, nether.geometry().wrapChunkZ(-1));
        assertNull(ordinary.geometry());
    }

    @Test void directTicketKeysAreStableAcrossStorageAndWithdrawal() {
        var ring = new RingGeometry(128, 2048);
        var torus = ring.netherTorus();
        for (int x : new int[]{-129, -6, -1, 0, 127, 128, 133, 256}) {
            long key = ChunkPos.pack(x, -1);
            long canonical = RingTicketStorageAccess.canonical(key, ring);
            assertEquals(ChunkPos.pack(Math.floorMod(x, 128), -1), canonical);
            assertEquals(canonical, RingTicketStorageAccess.canonical(canonical, ring));
            assertEquals(key, RingTicketStorageAccess.canonical(key, null));
            assertEquals(ChunkPos.pack(Math.floorMod(x, 128), torus.widthBlocks() / 16 - 1),
                    RingTicketStorageAccess.canonical(key, torus));
        }
        assertEquals(ChunkPos.INVALID_CHUNK_POS,
                RingTicketStorageAccess.canonical(ChunkPos.INVALID_CHUNK_POS, ring));
    }
}
