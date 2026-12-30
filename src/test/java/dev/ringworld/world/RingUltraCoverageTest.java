package dev.ringworld.world;

import dev.ringworld.net.RingUltraPayload;
import static dev.ringworld.world.RingUltraCoverage.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class RingUltraCoverageTest {
    @Test void sameHeightChangesAndWaterUnderTheCanopy() {
        int a = scan(100, -64, y -> y >= 98 ? LEAVES : y > 85 ? AIR : WATER);
        int b = scan(100, -64, y -> y >= 98 ? LEAVES : y > 94 ? AIR : SOLID);
        assertEquals(165, a >>> 23);
        assertEquals(165, b >>> 23);
        assertEquals(3, (a >>> 11) & 63);
        assertEquals(12, (a >>> 4) & 127);
        assertEquals(3, (b >>> 4) & 127);
        assertEquals(9, a & 15);
        assertEquals(1, b & 15);
        assertEquals(0, scan(100, -64, y -> LEAVES));
        assertEquals(0, scan(100, -64, y -> SOLID));
    }

    @Test void centeredWrapHasOneCopyAndAHalfOpenEastBoundary() {
        var g = new RingGeometry(512, 32768);
        assertEquals(0, center(g, -1.5));
        assertEquals(32640, center(g, -64.5));
        assertTrue(contains(g, 0, 2047, -16));
        assertTrue(contains(g, 0, 2000, 15));
        assertFalse(contains(g, 0, 1999, 15));
        assertFalse(contains(g, 0, 48, 0));
        assertFalse(contains(g, 0, 0, 16));
        assertEquals(512, radius(new RingGeometry(128, 1024)));
    }

    @Test void colourEditInvalidatesTheAffectedStripAndWestHaloAcrossTheWrap() {
        var g = new RingGeometry(128, 2048);
        var a = new RingTerrainAtlas(g, 9L, 1);
        for (int z = 0; z < 128; z++) for (int x = 0; x < 2048; x++) a.putCell(x, z, 90, 0x997755);
        var work = new RingSurfaceWork();
        var original = work.prepare(a.snapshot(), RingLodQuality.ULTRA, 2048, 128, null);
        var before = work.stripKeys(original);
        assertNotNull(before);
        a.putCell(2047, 42, 90, 0x224466);
        var after = work.stripKeys(work.prepare(a.snapshot(), RingLodQuality.ULTRA, 2048, 128, null));
        assertFalse(after.sameStrip(before, 0, RingVoxelStrip.WIDTH));
        assertFalse(after.sameStrip(before, 2048 - RingVoxelStrip.WIDTH, RingVoxelStrip.WIDTH));
        assertTrue(after.sameStrip(before, 1024, RingVoxelStrip.WIDTH));
    }

    @Test void noExtraDataForNonRingDimensionsOrIncompatibleGrids() {
        var g = new RingGeometry(128, 2048);
        assertTrue(supported(g));
        assertFalse(supported(g.netherTorus()));
        assertFalse(supported(new RingGeometry(128, 2064)));
        assertFalse(supported(new RingGeometry(2048, 32768)));
    }

    @Test void boundedBatchRoundTripsAndTruncatedDataCannotPartiallyApply() {
        var writer = new RingUltraPayload.Writer();
        var random = new java.util.Random(27);
        int[][] rows = new int[64][256];
        for (int i = 0; i < rows.length; i++) {
            for (int j = 0; j < 256; j++) rows[i][j] = random.nextInt();
            writer.add(2047 - i, i - 32, rows[i]);
        }
        assertTrue(writer.full());
        var packet = writer.encode(3, 5);
        var seen = new java.util.BitSet();
        assertTrue(packet.decode((x,z,values) -> {
            assertEquals(2047 - x, z + 32);
            assertArrayEquals(rows[z + 32], values);
            seen.set(z + 32);
        }));
        assertEquals(64, seen.cardinality());
        byte[] bad = java.util.Arrays.copyOf(packet.bytes(), packet.bytes().length - 1);
        assertFalse(new RingUltraPayload(3, 5, bad).decode((x,z,v) -> fail()));
    }
}
