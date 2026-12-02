package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasSurfaceInvalidationTest {
    @Test
    void lightNeighbourhoodUsesBlockPathsToEitherSampledHeight() {
        // Observed dark birch-leaf decay at (2001,79,-59) could not affect (2016,77,-48).
        assertFalse(RingAtlasSurfaceInvalidation.lightCanReachSample(15, 11, 79, 78));
        assertTrue(RingAtlasSurfaceInvalidation.lightCanReachSample(-14, 1, 78, 78));
        assertTrue(RingAtlasSurfaceInvalidation.lightCanReachSample(-14, 1, 77, 78));
        assertFalse(RingAtlasSurfaceInvalidation.lightCanReachSample(-14, 1, 76, 78));
    }

    @Test
    void removingSupportBelowAManufacturedTopQueuesItsColumn() {
        assertTrue(RingAtlasSurfaceInvalidation.mayAffectSurface(65, 252, true));
        assertFalse(RingAtlasSurfaceInvalidation.mayAffectSurface(65, 252, false));
        assertTrue(RingAtlasSurfaceInvalidation.mayAffectSurface(251, 252, false));
    }

    private static final RingGeometry GEOMETRY = new RingGeometry(256, 2_048);

    @Test
    void sideEditsIncludeTheFallbackAndDeepestCliffMaterial() {
        assertTrue(RingAtlasSurfaceInvalidation.mayAffectSide(180, 189));
        assertTrue(RingAtlasSurfaceInvalidation.mayAffectSide(164, 189));
        assertFalse(RingAtlasSurfaceInvalidation.mayAffectSide(163, 189));
    }

    @Test
    void mapsPresentationXToOneCanonicalCellAndBoundsFiniteZ() {
        assertEquals(new RingAtlasSurfaceInvalidation.Cell(0, 0),
                RingAtlasSurfaceInvalidation.cellFor(
                        GEOMETRY, 8, 2_052, GEOMETRY.minWidthZ() + 4).orElseThrow());
        assertTrue(RingAtlasSurfaceInvalidation.cellFor(
                GEOMETRY, 8, 0, GEOMETRY.maxWidthZ() + 1).isEmpty());
    }

    @Test
    void onlyChangesAtOrAboveStoredTopCanAffectSurface() {
        assertFalse(RingAtlasSurfaceInvalidation.mayAffectSurface(62, 64));
        assertTrue(RingAtlasSurfaceInvalidation.mayAffectSurface(63, 64));
        assertTrue(RingAtlasSurfaceInvalidation.mayAffectSurface(90, 64));
    }

    @Test
    void lightRadiusWrapsCanonicalXAndClampsAtFiniteZEdge() {
        var center = new RingAtlasSurfaceInvalidation.Cell(0, 0);
        var cells = RingAtlasSurfaceInvalidation.cellsWithinRadius(
                GEOMETRY, 8, center, 15);

        assertEquals(15, cells.size());
        assertTrue(cells.contains(new RingAtlasSurfaceInvalidation.Cell(255, 0)));
        assertTrue(cells.contains(new RingAtlasSurfaceInvalidation.Cell(254, 2)));
        assertTrue(cells.contains(new RingAtlasSurfaceInvalidation.Cell(2, 2)));
        assertFalse(cells.stream().anyMatch(cell -> cell.row() > 2));
    }

    @Test
    void invalidRadiusAndOutOfBoundsCenterFailClosed() {
        assertThrows(IllegalArgumentException.class, () ->
                RingAtlasSurfaceInvalidation.cellsWithinRadius(
                        GEOMETRY, 8, new RingAtlasSurfaceInvalidation.Cell(0, 0), -1));
        assertThrows(IllegalArgumentException.class, () ->
                RingAtlasSurfaceInvalidation.cellsWithinRadius(
                        GEOMETRY, 8, new RingAtlasSurfaceInvalidation.Cell(256, 0), 15));
    }
}
