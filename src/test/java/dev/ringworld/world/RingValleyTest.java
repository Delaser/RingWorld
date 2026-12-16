package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingValleyTest {
    @Test
    void villageSitesUseTheWholeFootprintIncludingTheSeam() {
        var route = new RingRiverRoute(new RingGeometry(256, 16384), 297, (x, z) -> 0);
        int z = (int)Math.round(route.centre(0));
        for (int x : new int[]{-16384, 0, 16384}) {
            assertTrue(route.intersectsBoatLane(x - 9, x + 3, z + 2, z + 6));
            assertTrue(route.intersectsBoatLane(x, x, z - 2, z - 2));
            assertFalse(route.intersectsBoatLane(x, x, z + 3, z + 8));
            assertFalse(route.intersectsBoatLane(x - 9, x + 3, 120, 121));
        }
    }

    @Test
    void portalMovesAsOneTemplateAndStopsOnceClear() {
        // Sea-level ruined portal at X 23201..23210, Large ring, seed 297.
        double low = 45.2104587713304;
        double high = 48.3919891769824;
        int shift = RingMacroTerrain.fitTemplate(low, high, 43, 54, -251, 250);
        assertEquals(10, shift);
        assertEquals(55, 45 + shift); // chest stays two blocks inside the near edge
        assertEquals(0, RingMacroTerrain.fitTemplate(low, high, 43 + shift, 54 + shift, -251, 250));
        assertEquals(-10, RingMacroTerrain.fitTemplate(-high, -low, -54, -43, -251, 250));
    }

    @Test
    void deepOpenWaterCanCarryBubblesButSolidCoverStopsThem() {
        assertTrue(RingRiverWater.exposedBed(56, 63, y -> fail("no intervening blocks")));
        assertTrue(RingRiverWater.exposedBed(43, 63, y -> y >= 44 && y <= 56));
        assertFalse(RingRiverWater.exposedBed(43, 63, y -> y != 44));
        assertFalse(RingRiverWater.exposedBed(43, 63, y -> y != 56));
        assertFalse(RingRiverWater.exposedBed(55, 63, y -> false));
    }

    @Test
    void riverLaneKeepsExactEdgesAcrossTheWrap() {
        var geometry = new RingGeometry(128, 2048);
        var route = new RingRiverRoute(geometry, 297, (x, z) -> 0);
        double centre = route.centre(geometry.wrapX(-1));
        assertEquals(centre, route.centre(2047));
        for (int dz = -3; dz <= 3; dz++) {
            double offset = Math.round(centre) + dz - centre;
            assertEquals(Math.abs(offset) <= 2.5, RingRiverWater.inLane(offset));
        }
        for (int sign : new int[]{-1, 1}) {
            assertTrue(RingRiverWater.inLane(sign * 2.5));
            assertFalse(RingRiverWater.inLane(sign * Math.nextUp(2.5)));
        }
        assertFalse(RingRiverWater.exposedBed(57, 63, y -> fail("above the river bed")));
        assertFalse(RingRiverWater.exposedBed(43, 63, y -> {
            assertTrue(y <= 48);
            return y < 48;
        }));
    }

    @Test
    void wreckKeepsItsWholeFootprintBetweenLaneAndRim() {
        assertEquals(-8, RingMacroTerrain.fitTemplate(15, 18, 11, 19, -123, 122));
        assertEquals(11, RingMacroTerrain.fitTemplate(15, 18, 11, 19, 5, 122));
        assertEquals(0, RingMacroTerrain.fitTemplate(15, 18, -5, 12, -123, 122));
        assertEquals(0, RingMacroTerrain.fitTemplate(15, 18, 11, 19, 5, 25));
    }

    @Test
    void irregularIceAndTunnelProfilesJoinAtTheSeamAndKeepTheLane() {
        var terrain = new RingMacroTerrain(new RingGeometry(256, 16384), 297,
                RingWorldGenerationSettings.DEFAULT.withContinuousRiver(true));
        double min = 10, max = 0;
        int different = 0;
        for (int x = 0; x < 16384; x += 3) {
            double north = terrain.iceMargin(x, true, 12);
            double south = terrain.iceMargin(x, false, 12);
            assertEquals(north, terrain.iceMargin(x - 16384, true, 12));
            assertEquals(south, terrain.iceMargin(x + 16384, false, 12));
            assertTrue(north >= 2.5 && north <= 9.5 && south >= 2.5 && south <= 9.5);
            min = Math.min(north, min);
            max = Math.max(north, max);
            if (Math.round(north) != Math.round(south)) different++;
            var mode = RingMacroTerrain.Mode.FINAL_DENSITY;
            assertTrue(terrain.adjust(mode, 1, 67, 63, 0, 0.99, x, -7) < 0);
            assertEquals(1, terrain.adjust(mode, 1, 74, 63, 0, 1, x, 0));
            assertEquals(terrain.adjust(mode, 1, 66, 63, 0, .6, x, 3),
                    terrain.adjust(mode, 1, 66, 63, 0, .6, x - 16384, 3));
        }
        assertTrue(max - min > 4 && different > 2000);
    }

    @Test
    void magmaGuardIsLimitedToTheCentreBed() {
        for (double offset : new double[]{-2.5, -1, 0, 1, 2.5}) {
            assertTrue(RingRiverWater.centreBed(56 - 63, offset));
            assertFalse(RingRiverWater.centreBed(55 - 63, offset));
            assertFalse(RingRiverWater.centreBed(57 - 63, offset));
        }
        assertFalse(RingRiverWater.centreBed(-7, 2.51));
        assertFalse(RingRiverWater.centreBed(-7, -2.51));
    }

    @Test
    void costFieldGuidesTheRiverAndTheSeamHasNoKink() {
        for (int width : new int[]{128, 256, 512}) {
            RingGeometry geometry = new RingGeometry(width, 2048);
            for (long seed : new long[]{297, 12345, -1, Long.MIN_VALUE}) {
                var north = new RingRiverRoute(geometry, seed, (x, z) -> Math.abs(z + 16));
                var south = new RingRiverRoute(geometry, seed, (x, z) -> Math.abs(z - 16));
                var route = new RingRiverRoute(geometry, seed, (x, z) -> 0);
                assertTrue(north.centre(0) < -12 && south.centre(0) > 12);
                double min = 0, max = 0;
                for (int x = 0; x < 2048; x++) {
                    double centre = route.centre(x);
                    min = Math.min(min, centre);
                    max = Math.max(max, centre);
                    assertTrue(route.width(x) > 0);
                    assertTrue(Math.abs(centre) + 2 + route.width(x) * 1.65
                            < width / 2 - RingWallStyle.MAX_THICKNESS);
                    assertTrue(Math.abs(centre - route.centre((x + 1) % 2048)) < 0.8);
                    assertEquals(1, RingMacroTerrain.bore(centre, route.width(x), Math.round(centre) + 1));
                }
                assertTrue(max - min > 6);
                assertEquals(route.centre(0), route.centre(2048), 1e-10);
                assertEquals(route.width(0), route.width(2048), 1e-10);
                assertEquals(route.centre(0) - route.centre(2047.99),
                        route.centre(.01) - route.centre(0), 1e-5);
            }
        }
    }

    @Test
    void tunnelRetainsRoofAndSurfaceWhileOldWorldKeepsRavine() {
        var geometry = new RingGeometry(128, 2048);
        var original = new RingWorldGenerationSettings(RingAtlasFidelity.BALANCED,
                RingWorldLayout.VANILLA, true, true, 1);
        assertEquals(1, original.withAtlasFidelity(RingAtlasFidelity.VERY_HIGH).formatVersion());
        var legacy = new RingMacroTerrain(geometry, 297, original);
        var current = new RingMacroTerrain(geometry, 297,
                RingWorldGenerationSettings.DEFAULT.withContinuousRiver(true));
        var density = RingMacroTerrain.Mode.FINAL_DENSITY;
        assertTrue(legacy.adjust(density, 1, 124, 63, 0, 1, 0, 0) < 0);
        for (int y = 57; y <= 68; y++) assertTrue(current.adjust(density, 1, y, 63, 0, 1, 0, 0) < 0);
        for (int y : new int[]{-30, 56, 74, 124}) assertEquals(1, current.adjust(density, 1, y, 63, 0, 1, 0, 0));
        double lowest = 11, highest = 0;
        for (int x = 0; x < 2048; x++) {
            double height = current.archHeight(x, -3);
            assertEquals(height, current.archHeight(x - 2048, -3));
            assertTrue(height >= 5.5 && height <= 10.5);
            lowest = Math.min(lowest, height);
            highest = Math.max(highest, height);
        }
        assertTrue(highest - lowest > 2);
        assertEquals(155, current.adjust(RingMacroTerrain.Mode.SURFACE, 155, 0, 63, 0, 1, 0, 0));
        assertEquals(1, current.adjust(density, 1, 69, 63, 0, 0.4, 0, 0));
        assertEquals(RingWorldGenerationSettings.DEFAULT, RingWorldGenerationSettings.DEFAULT
                .withContinuousRiver(true).withMoreStructures(true).withContinuousRiver(false).withMoreStructures(false));
    }

    @Test
    void oldVillageGridMissesTheEntireSmallWidth() {
        var geometry = new RingGeometry(128, 2048);
        int old = 0, current = 0;
        for (int x = 0; x < 128; x++) {
            for (int z = -4; z <= 3; z++) {
                if (RingStructureDensity.isAdditionalCandidate(297, geometry, "minecraft:villages".hashCode(),
                        34, 8, x, z)) old++;
                if (RingStructureDensity.finiteCandidate(297, geometry, "villages", 34, 8, x, z)) current++;
            }
        }
        assertEquals(0, old);
        assertEquals(1, current);
    }

    @Test
    void finiteGridUsesBothHalvesOfNarrowRingsAndHonoursSeparation() {
        for (int width : new int[]{128, 256, 512}) {
            var g = new RingGeometry(width, 16384);
            int negative = 0, positive = 0;
            for (int seed = 0; seed < 8; seed++) {
                var points = new java.util.ArrayList<int[]>();
                for (int x = 0; x < g.circumferenceChunks(); x++) {
                    for (int z = g.minChunkZ(); z <= g.maxChunkZ(); z++) {
                        if (!RingStructureDensity.finiteCandidate(seed, g, "villages", 34, 8, x, z)) continue;
                        assertTrue(RingStructureDensity.finiteCandidate(seed, g, "villages", 34, 8, x - 1024, z));
                        assertTrue(z > g.minChunkZ() && z < g.maxChunkZ());
                        for (var point : points) {
                            int dx = x - point[0];
                            assertTrue(Math.min(dx, 1024 - dx) > 8 || Math.abs(z - point[1]) > 8);
                        }
                        points.add(new int[]{x,z});
                        if (z < 0) negative++; else positive++;
                    }
                }
                assertFalse(points.isEmpty());
            }
            assertTrue(negative > 0 && positive > 0);
            for (String id : new String[]{"ocean_monuments", "strongholds", "mineshafts", "custom"}) {
                assertFalse(RingStructureDensity.finiteCandidate(3, g, id, 34, 8, 0, 0));
            }
        }
    }
}
