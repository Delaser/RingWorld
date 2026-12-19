package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingPreviewRimTest {
    private static final double Y = RingSurfaceMeshRefreshPolicy.displayReferenceY(false, 64, 63);

    @Test
    void onlyPartialStandardOverworldMeshesProvideAPlane() {
        var g = new RingGeometry(128, 2048);
        assertNull(RingSurfaceMeshRefreshPolicy.preview(g, true, Y, 5));
        assertNull(RingSurfaceMeshRefreshPolicy.preview(g.netherTorus(), false, Y, 5));
        for (double y : new double[]{64, 84, Double.NaN}) {
            assertNull(RingSurfaceMeshRefreshPolicy.preview(g, false, y, 5));
        }
    }

    @Test
    void cameraMustBeInsideBothActualFacesAndAboveTheFloorDuringStreaming() {
        for (int width : new int[]{128, 416, 512}) {
            var g = new RingGeometry(width, 2048);
            for (int thickness : new int[]{1, 5, 9}) {
                var preview = RingSurfaceMeshRefreshPolicy.preview(g, false, Y, thickness);
                assertNotNull(preview);
                assertFalse(preview.needsBacking(true, 65.62, 0));
                for (double y : new double[]{Y - 5, Y, g.physicalCenterY(), Double.NaN}) {
                    assertFalse(preview.needsBacking(false, y, 0));
                }
                for (int sign : new int[]{-1, 1}) {
                    double edge = width / 2.0 - thickness;
                    assertTrue(preview.needsBacking(false, 65.62, sign * (edge - 0.1)));
                    assertFalse(preview.needsBacking(false, 65.62, sign * edge));
                    assertFalse(preview.needsBacking(false, 65.62, sign * (edge + 1)));
                }
            }
        }
    }

    // Same perspective and ordered far tail as ringworld_depth.glsl.
    private static float depth(double w, double far) {
        double a = far / (far - .05);
        double b = -.05 * a;
        double join = b / (.99995 - a);
        return (float)Math.min(a + b / w, 1.0 - .00005 * join / w);
    }

    @Test
    void aSubmergedRimCannotBeatTheFallbackAlongThePortalViewRay() {
        // Six chunks, 960 x 540, yaw 63.435, pitch 10, pixel (218,230).
        // The floor is geometrically nearer but its backing used to lose.
        var g = new RingGeometry(128, 2048);
        var preview = RingSurfaceMeshRefreshPolicy.preview(g, false, Y, 5);
        var profile = RingRenderProfile.create(g, 96.0);
        double backing = 1.05 * profile.liveFadeEndBlocks();
        double floorW = 30.60, floorDistance = 37.11;
        double rimW = 60.12, rimDistance = 72.84;
        assertTrue(floorDistance < 2 * profile.proxyFadeStartBlocks() - profile.liveFadeStartBlocks());
        assertTrue(rimDistance > profile.proxyFadeStartBlocks());
        double far = 384;
        float oldRim = depth(rimW + 1.5, far);
        float fill = depth(floorW * backing / floorDistance, far);
        assertTrue(depth(floorW, far) < oldRim && oldRim < fill);
        double behind = backing * preview.chordScale(g.radius()) * 1.01 + 1.5;
        float repaired = Math.max(oldRim, depth(behind * rimW / rimDistance, far));
        assertTrue(fill < repaired && repaired < 1.0F);
        assertTrue(depth(65, far) < repaired);
    }

    @Test
    void rayBoundSurvivesCorrectionWidthsDistancesAndTheDepthJoin() {
        for (int c : new int[]{1024, 2048, 16384, 32768}) {
            var g = new RingGeometry(128, c);
            var preview = RingSurfaceMeshRefreshPolicy.preview(g, false, Y, 5);
            for (int chunks : new int[]{2, 6, 12, 24, 32}) {
                double far = 64.0 * chunks;
                double backing = 1.05 * RingRenderProfile.create(g, chunks * 16).liveFadeEndBlocks();
                for (int core : new int[]{1, 3, 8}) {
                    var projection = RingNearbyProjection.create(g, 65.62, 320, core);
                    double scale = preview.chordScale(projection.referenceRadius());
                    for (double x = 1; x <= c / 2.0; x *= 1.5) {
                        double arc = projection.angle(x, Y) * projection.radiusAt(Y);
                        assertTrue(arc <= scale * x + 0.001);
                    }
                    for (double cosine : new double[]{0.33, 0.65, 1.0}) {
                        float limit = depth(cosine * backing * scale, far);
                        float behind = depth(cosine * (backing * scale * 1.01 + 1.5), far);
                        assertTrue(limit < behind && behind < 1.0F);
                    }
                }
            }
        }
    }
}
