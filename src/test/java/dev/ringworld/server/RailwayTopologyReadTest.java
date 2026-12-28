package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RailwayTopologyReadTest {
    @Test void earlyReadUsesSavedMarkerAndRestoresEvenAfterFailure() {
        var original = RingNether.forGraph();
        var torus = new RingGeometry(128, 2048).netherTorus();
        assertThrows(IllegalStateException.class, () -> RingNether.withSavedGraphTopology(torus, () -> {
            assertTrue(RingNether.periodicId("minecraft:the_nether"));
            assertEquals(1024, RingNether.forGraph().widthBlocks());
            assertEquals(-1.0, RingNether.forGraph().nearestImageZ(1023, 0));
            RingNether.withSavedGraphTopology((RingGeometry) null, () -> {
                assertFalse(RingNether.periodicId("minecraft:the_nether"));
                assertTrue(RingNether.periodicId("minecraft:overworld"));
                return null;
            });
            assertSame(torus, RingNether.forGraph());
            throw new IllegalStateException("simulated failed read");
        }));
        assertSame(original, RingNether.forGraph());
    }
}
