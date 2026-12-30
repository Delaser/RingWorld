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
