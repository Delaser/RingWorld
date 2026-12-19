package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingStructureWindowTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048).netherTorus();

    @Test void crossingFortressKeepsItsOwnCoordinatesAndGetsAllSevenFarWindows() {
        var box = new BoundingBox(1019, 52, -12, 1110, 77, 106);
        var original = box.getCenter();
        for (int x = 63; x <= 69; x++) {
            var target = new ChunkPos(x, 63);
            var area = new BoundingBox(x * 16, 0, 1008, x * 16 + 15, 127, 1023);
            var translated = RingStructureWindow.window(box, area, RING);
            assertFalse(box.intersects(area));
            assertTrue(box.intersects(translated));
            assertEquals(-16, translated.minZ());
            assertEquals(127, translated.maxY());
            assertEquals(new ChunkPos(x, -1), RingStructureWindow.chunk(box, target, RING));
            assertEquals(1008, area.minZ());
        }
        assertEquals(original, box.getCenter());
        assertEquals(new BlockPos(1040, 55, -10), RingStructureWindow.near(box, 1040, 55, 1014, RING));
    }

    @Test void distanceUsesBothAxesAndPreservesTheEightChunkValidationLimit() {
        var start = new ChunkPos(66, 2);
        assertEquals(3, RingStructureWindow.referenceDistance(start, new ChunkPos(63, 63), RING));
        assertEquals(8, RingStructureWindow.referenceDistance(start, new ChunkPos(58, 58), RING));
        assertEquals(9, RingStructureWindow.referenceDistance(start, new ChunkPos(57, 57), RING));
        assertEquals(1, RingStructureWindow.referenceDistance(new ChunkPos(0, 0), new ChunkPos(127, 63), RING));
        var both = new BoundingBox(2038, 40, 1010, 2100, 65, 1030);
        assertEquals(new ChunkPos(128, 64), RingStructureWindow.chunk(both, new ChunkPos(0, 0), RING));
    }

    @Test void ordinaryPlacementKeepsTheOriginalWindow() {
        var box = new BoundingBox(100, 30, 80, 120, 45, 99);
        var chunk = new ChunkPos(6, 5);
        var target = new BoundingBox(96, 0, 80, 111, 127, 95);
        assertSame(chunk, RingStructureWindow.chunk(box, chunk, RING));
        assertSame(target, RingStructureWindow.window(box, target, RING));
        assertTrue(RingStructureWindow.needsImage(box, 2148, 80, 2158, 95, RING));
    }

    @Test void aliasesRemainInvalidAndOtherWorldsKeepVanillaDistance() {
        var start = new ChunkPos(0, 0);
        for (var alias : new ChunkPos[]{new ChunkPos(-1, 0), new ChunkPos(0, -1),
                new ChunkPos(128, 0), new ChunkPos(0, 64), new ChunkPos(Integer.MIN_VALUE, 0)}) {
            assertTrue(RingStructureWindow.referenceDistance(start, alias, RING) > 8);
            assertTrue(RingStructureWindow.referenceDistance(alias, start, RING) > 8);
        }
        var end = new ChunkPos(127, 63);
        assertEquals(127, RingStructureWindow.referenceDistance(start, end, null));
        assertEquals(127, RingStructureWindow.referenceDistance(start, end, new RingGeometry(128, 2048)));
    }
}
