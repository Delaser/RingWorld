package dev.ringworld.world;

import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import static dev.ringworld.world.RingAtlasColumnSurface.Material.*;
import static org.junit.jupiter.api.Assertions.*;

class RingAtlasColumnSurfaceTest {
    @Test void oneBlockDeckCrossesTheWrapWithoutLosingThreeOfFourCells() {
        int single = select(y -> y <= 150 ? TERRAIN : y >= 173 ? BUILT : AIR, 174);
        assertEquals(150, single);
        int natural = select(y -> y <= 150 || y >= 173 ? TERRAIN : AIR, 174);
        assertEquals(174, natural);
        int deck = 0, roof = 0;
        for (int x : new int[]{32767, 0}) for (int z : new int[]{-98, -97}) {
            if (RingAtlasColumnSurface.sampleLayer(x, z, 174, single)) deck++;
            if (RingAtlasColumnSurface.sampleLayer(x, z, 174, natural)) roof++;
        }
        assertEquals(4, deck);
        assertEquals(1, roof);
        assertFalse(RingAtlasColumnSurface.sampleLayer(0, -98, 150, 150));
    }

    @Test void omitsThinBuildsAndFindsTerrainUnderStackedPlatforms() {
        assertEquals(64, select(y -> y <= 64 ? TERRAIN : y >= 200 ? BUILT : AIR));
        assertEquals(64, select(y -> y <= 64 ? TERRAIN
                : y >= 200 || y >= 100 && y <= 110 ? BUILT : AIR));
    }
    @Test void keepsNaturalRoofsVegetationUnknownMaterialsAndSupportedBuilds() {
        assertEquals(220, select(y -> y <= 64 || y >= 200 ? TERRAIN : AIR));
        assertEquals(220, select(y -> y <= 64 || y == 200 ? TERRAIN : y > 200 ? BUILT : AIR));
        assertEquals(220, select(y -> y <= 64 ? TERRAIN : BUILT));
        assertEquals(220, select(y -> y <= 200 ? TERRAIN : y >= 208 ? BUILT : AIR));
        assertEquals(220, select(y -> y <= 64 ? TERRAIN : y >= 156 ? BUILT : AIR));
    }
    @Test void acceptsExactEightBlockGapAndSixtyFourBlockThickness() {
        assertEquals(64, select(y -> y <= 64 ? TERRAIN : y >= 73 && y <= 136 ? BUILT : AIR, 136));
        assertEquals(137, select(y -> y <= 64 ? TERRAIN : y >= 73 ? BUILT : AIR, 137));
    }
    @Test void floatingStorageLeavesTheActualWaterSurfaceAtTheRim() {
        for (String id : new String[]{"barrel", "chest", "trapped_chest", "ender_chest",
                "shulker_box", "red_shulker_box"}) {
            var storage = RingAtlasColumnSurface.untaggedMaterial("minecraft", id);
            assertEquals(BUILT, storage, id);
            // Y288 over water at Y62 used to produce an Atlas face from Y63 to Y289.
            assertEquals(63, 1 + select(y -> y == 288 ? storage : y <= 62 ? TERRAIN : AIR, 288), id);
            assertEquals(288, select(y -> y == 288 ? storage : TERRAIN, 288), id);
            assertEquals(288, select(y -> y == 288 ? storage : y <= 280 ? TERRAIN : AIR, 288), id);
            assertEquals(288, select(y -> y == 288 ? storage : AIR, 288), id);
        }
    }

    @Test void storageNamesDoNotClassifyUnknownOrNaturalRoofsAsDetached() {
        for (String id : new String[]{"barrel", "chest", "red_shulker_box", "iron_block"})
            assertEquals(TERRAIN, RingAtlasColumnSurface.untaggedMaterial("example", id));
        for (String id : new String[]{"oak_log", "bee_nest", "stone", "water", "new_chest"})
            assertEquals(TERRAIN, RingAtlasColumnSurface.untaggedMaterial("minecraft", id));
        assertEquals(BUILT, RingAtlasColumnSurface.untaggedMaterial("minecraft", "quartz_block"));
    }

    @Test void hasBoundedReadsAndRetainsBuildsWithoutGround() {
        int[] reads = {0};
        assertEquals(319, RingAtlasColumnSurface.select(319, -64, y -> {
            assertTrue(y >= -64 && y <= 319); reads[0]++;
            return y == 319 ? BUILT : AIR;
        }));
        assertTrue(reads[0] <= 386);
        assertEquals(-65, RingAtlasColumnSurface.select(-65, -64, y -> {
            fail("empty columns must not read outside the world"); return AIR;
        }));
        reads[0] = 0;
        assertEquals(220, RingAtlasColumnSurface.select(220, -64, y -> { reads[0]++; return TERRAIN; }));
        assertEquals(1, reads[0]);
    }
    private static int select(IntFunction<RingAtlasColumnSurface.Material> column) { return select(column, 220); }
    private static int select(IntFunction<RingAtlasColumnSurface.Material> column, int top) {
        return RingAtlasColumnSurface.select(top, -64, column);
    }
}
