package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingSurfaceMeshRefreshPolicyTest {
    @Test
    void incompleteStandardMeshMeetsTheWaterSurfaceThroughTheWrap() {
        double displayY = RingSurfaceMeshRefreshPolicy.displayReferenceY(false, 64, 63);
        assertEquals(62 + 8.0 / 9.0, displayY, 1.0e-12);
        RingGeometry geometry = new RingGeometry(128, 2048);
        RingTerrainAtlas atlas = new RingTerrainAtlas(geometry, 700L, 8);
        var mesh = RingSurfaceMesh.build(geometry, atlas, false, displayY);
        var first = mesh.triangleVertex(0, 0, 0);
        var last = mesh.triangleVertex(mesh.segments() - 1, 0, 1);
        assertEquals(displayY, geometry.physicalCenterY() + first.y(), 0.0001);
        assertEquals(first.y(), last.y());
        assertEquals(64.0, geometry.surfaceReferenceY());
    }

    @Test
    void detailedMeshAndOtherSeaLevelsKeepTheirOriginalDatum() {
        assertEquals(64.0, RingSurfaceMeshRefreshPolicy.displayReferenceY(true, 64, 63));
        assertEquals(64.0, RingSurfaceMeshRefreshPolicy.displayReferenceY(false, 64, 32));
        assertEquals(84.0, RingSurfaceMeshRefreshPolicy.displayReferenceY(false, 84, 83));
        assertEquals(64.0, RingSurfaceMeshRefreshPolicy.displayReferenceY(false, 64, Integer.MIN_VALUE));
    }

    @Test
    void partialAtlasReusesReferenceHeightMeshAcrossTextureRevisions() {
        assertFalse(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                true, true, false, false, 9L, -1L));
    }

    @Test
    void completeAtlasRebuildsHeightMeshOnlyWhenHeightsChange() {
        assertFalse(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                true, true, true, true, 9L, 9L));
        assertFalse(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                true, true, true, true, 9L, 9L));
        assertTrue(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                true, true, true, true, 10L, 9L));
    }

    @Test
    void layoutAndCompletionTransitionsAlwaysRebuild() {
        assertTrue(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                false, true, true, true, 3L, 3L));
        assertTrue(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                true, false, true, true, 3L, 3L));
        assertTrue(RingSurfaceMeshRefreshPolicy.shouldRebuild(
                true, true, true, false, 3L, -1L));
    }
}
