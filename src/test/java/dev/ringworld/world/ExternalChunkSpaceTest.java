package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ExternalChunkSpaceTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    @Test
    void overworldLongitudesAreImagesInsideTheBand() {
        for (int x : new int[]{-1, 0, 127, 128, 1_280_064}) {
            assertFalse(ExternalChunkSpace.outsideLayout(RING, x, -4));
            assertFalse(ExternalChunkSpace.outsideLayout(RING, x, 3));
            assertTrue(ExternalChunkSpace.outsideLayout(RING, x, -5));
            assertTrue(ExternalChunkSpace.outsideLayout(RING, x, 4));
        }
    }

    @Test
    void torusChecksOutsideEitherAxisAndRequiresExplicitOwnership() {
        var torus = RING.netherTorus();
        assertFalse(ExternalChunkSpace.outsideLayout(torus, 0, 0));
        assertFalse(ExternalChunkSpace.outsideLayout(torus, 127, 63));
        for (int[] pos : new int[][]{{0, -1}, {-1, 0}, {128, 0}, {0, 64}, {1_280_064, 1_280_064}}) {
            assertTrue(ExternalChunkSpace.outsideLayout(torus, pos[0], pos[1]));
            assertFalse(ExternalChunkSpace.owns(null, torus, pos[0], pos[1]));
        }
    }
}
