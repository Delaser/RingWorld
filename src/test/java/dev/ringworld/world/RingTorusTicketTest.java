package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingTorusTicketTest {
    @Test void removalUsesTheSameNeighboursAsPropagation() {
        var band = new RingGeometry(128, 2048);
        var torus = band.netherTorus();
        var nether = new RingChunkLevelContext.Tracker();
        var overworld = new RingChunkLevelContext.Tracker();
        var other = new RingChunkLevelContext.Tracker();
        RingChunkLevelContext.run(torus, () -> {
            nether.onPropagation();
            RingChunkLevelContext.run(null, () -> {
                other.onPropagation();
                assertNull(other.geometry());
                return false;
            });
            assertSame(torus, RingChunkLevelContext.activeGeometry());
            return true;
        });
        assertNull(RingChunkLevelContext.activeGeometry());
        assertEquals(63, nether.geometry().wrapChunkZ(-1));
        assertEquals(0, nether.geometry().wrapChunkZ(64));
        RingChunkLevelContext.run(band, () -> {
            overworld.onPropagation();
            assertEquals(-1, overworld.geometry().wrapChunkZ(-1));
            assertSame(torus, nether.geometry());
            assertNull(other.geometry());
            return true;
        });
        assertSame(band, overworld.geometry());
        assertNull(other.geometry());
    }
}
