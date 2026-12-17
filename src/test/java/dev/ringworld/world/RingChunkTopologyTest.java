package dev.ringworld.world;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingChunkTopologyTest {
    @BeforeAll
    static void bootstrapChunkMap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Pure graph fixture only; it is deliberately smaller than playable render geometry. */
    private final RingChunkTopology topology = new RingChunkTopology(100);

    @Test
    void canonicalizesEveryPeriodicImage() {
        assertEquals(0, topology.canonicalX(100));
        assertEquals(99, topology.canonicalX(-1));
        assertEquals(2, topology.canonicalX(302));
    }

    @Test
    void chunkDistanceCrossesTheJoinedEdge() {
        assertEquals(1, topology.distanceX(99, 0));
        assertEquals(2, topology.distanceX(99, 1));
        assertEquals(2, topology.distanceX(-1, 101));
    }

    @Test
    void entitySimulationDistanceUsesTheNearestPeriodicChunk() {
        RingGeometry geometry = new RingGeometry(416, 2_048);

        assertTrue(RingChunkCoordinates.isWithinSimulationDistance(
                127, 0, 0, 0, 5, geometry));
        assertTrue(RingChunkCoordinates.isWithinSimulationDistance(
                0, 5, 127, 0, 5, geometry));
        assertFalse(RingChunkCoordinates.isWithinSimulationDistance(
                0, 6, 127, 0, 5, geometry));
        assertFalse(RingChunkCoordinates.isWithinSimulationDistance(
                64, 0, 0, 0, 5, geometry));
    }

    @Test
    void watchWindowUsesPeriodicDistance() {
        assertTrue(topology.isWithinVanillaDistance(99, 0, 6, 0, 0, true));
        assertTrue(topology.isWithinVanillaDistance(0, 0, 6, 100, 0, true));
        assertFalse(topology.isWithinVanillaDistance(99, 0, 6, 50, 0, true));
    }

    @Test
    void seamStepDiffsTheWatchWindowIncrementally() {
        assertFalse(RingChunkFilter.requiresFullRekey(
                99, 0, 6, 6, 100, 100, -10, 9, -10, 9));
        assertFalse(RingChunkFilter.requiresFullRekey(
                0, 99, 6, 6, 100, 100, -10, 9, -10, 9));
    }

    @Test
    void longTeleportRekeysTheWholeWatchWindow() {
        assertTrue(RingChunkFilter.requiresFullRekey(
                0, 40, 6, 6, 100, 100, -10, 9, -10, 9));
        assertTrue(RingChunkFilter.requiresFullRekey(
                40, 0, 6, 6, 100, 100, -10, 9, -10, 9));
    }

    @Test
    void enumeratedWatchWindowMatchesFoldedNativeWindow() {
        for (int circumference : new int[]{8, 128}) {
            for (int distance : new int[]{3, 7, 29}) {
                for (int centerX : new int[]{-1, 0, circumference * 2 + 1}) {
                    RingChunkFilter filter = new RingChunkFilter(new ChunkPos(centerX, -4),
                            distance, circumference, -4, 3);
                    Set<ChunkPos> expected = nativeWindow(filter);
                    Set<ChunkPos> emitted = new HashSet<>();
                    filter.forEach(pos -> assertTrue(emitted.add(pos), "duplicate watch " + pos));
                    assertEquals(expected, emitted);
                }
            }
        }
    }

    @Test
    void seamTravelAndViewDistanceChangesEmitTheNativeWindowDifference() {
        RingChunkFilter previous = new RingChunkFilter(new ChunkPos(127, -4), 7, 128, -4, 3);
        for (RingChunkFilter next : new RingChunkFilter[]{
                new RingChunkFilter(new ChunkPos(0, -5), 7, 128, -4, 3),
                new RingChunkFilter(new ChunkPos(0, -5), 29, 128, -4, 3),
                new RingChunkFilter(new ChunkPos(-1, -4), 3, 128, -4, 3),
                new RingChunkFilter(new ChunkPos(64, 4), 3, 128, -4, 3)}) {
            Set<ChunkPos> added = new HashSet<>();
            Set<ChunkPos> removed = new HashSet<>();
            RingChunkFilter.forEachChanged(previous, next,
                    pos -> assertTrue(added.add(pos)), pos -> assertTrue(removed.add(pos)));
            Set<ChunkPos> expectedAdded = nativeWindow(next);
            expectedAdded.removeAll(nativeWindow(previous));
            Set<ChunkPos> expectedRemoved = nativeWindow(previous);
            expectedRemoved.removeAll(nativeWindow(next));
            assertEquals(expectedAdded, added);
            assertEquals(expectedRemoved, removed);
            previous = next;
        }
    }

    private static Set<ChunkPos> nativeWindow(RingChunkFilter filter) {
        Set<ChunkPos> expected = new HashSet<>();
        int x = filter.logicalCenterX();
        int z = filter.center().z;
        int radius = filter.viewDistance() + 2;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (ChunkMap.isChunkInRange(x + dx, z + dz, x, z, filter.viewDistance())) {
                    expected.add(new ChunkPos(Math.floorMod(x + dx, filter.circumferenceChunks()), z + dz));
                }
            }
        }
        return expected;
    }

    @Test
    void watchWindowIncludesTerrainAndNearbyExteriorButRemainsBounded() {
        int included = 0;
        for (int x = 0; x < 100; x++) {
            for (int z = -10; z <= 9; z++) {
                if (RingChunkFilter.isWithinRingDistance(
                        100, 0, 0, 100, -10, 9, x, z, false)) included++;
            }
        }

        assertEquals(2_000, included);
        assertTrue(RingChunkFilter.isWithinRingDistance(
                100, 0, 0, 100, -10, 9, 50, -10, false));
        assertTrue(RingChunkFilter.isWithinRingDistance(
                100, 0, 0, 100, -10, 9, 50, 9, false));
        assertTrue(RingChunkFilter.isWithinRingDistance(
                100, 0, 0, 100, -10, 9, 0, -11, false));
        assertTrue(RingChunkFilter.isWithinRingDistance(
                100, 0, 0, 100, -10, 9, 0, 10, false));
        assertFalse(RingChunkFilter.isWithinRingDistance(
                100, 0, 0, 100, -10, 9, 0, 200, false));
    }
}
