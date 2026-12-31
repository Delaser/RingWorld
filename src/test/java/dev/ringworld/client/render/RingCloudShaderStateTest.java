package dev.ringworld.client.render;

import dev.ringworld.client.chart.ChartClouds;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingCloudShaderStateTest {
    @Test void originMovesKeepCloudCellAndWindContinuousWithoutFoldingTravel() {
        long offset = 0;
        for (int step : new int[]{69_632, -65_536, -69_632, 69_632, 65_536, -69_632}) {
            offset += step;
            long origin = offset;
            ChartClouds level = () -> origin;
            for (float time : new float[]{0F, 469.875F, 470.5F, 1_234_567.5F}) {
                for (double travel : new double[]{0.5, 2048.5, -12.25, 24_576.75}) {
                    double sampled = level.ringworld$cloudX(travel + origin);
                    assertEquals(travel, sampled);
                    RingCloudShaderState.updateOffsets(time, travel, 132, 0, 128F);
                    float cell = RingCloudShaderState.cellX();
                    RingCloudShaderState.updateOffsets(time, sampled, 132, 0, 128F);
                    assertEquals(cell, RingCloudShaderState.cellX());
                }
            }
        }
        assertEquals(0, offset);
    }

    @Test void newLevelHasIndependentCloudOriginEvenAfterManyLaps() {
        long origin = 65_536L * 40_000;
        ChartClouds oldLevel = () -> origin;
        ChartClouds newLevel = () -> 0;
        assertEquals(0.5 - origin, oldLevel.ringworld$cloudX(0.5));
        assertEquals(0.5, newLevel.ringworld$cloudX(0.5));
    }

    @Test void nearerCloudKeepsDepthPriorityOnBothSidesOfTheAtlasJoin() throws java.io.IOException {
        var root = java.nio.file.Path.of("").toAbsolutePath();
        while (root != null && !java.nio.file.Files.isDirectory(root.resolve("src/client/resources/assets"))) {
            root = root.getParent();
        }
        var shaders = root.resolve("src/client/resources/assets");
        String depth = java.nio.file.Files.readString(shaders.resolve("minecraft/shaders/include/ringworld_depth.glsl"));
        String cloud = java.nio.file.Files.readString(shaders.resolve("minecraft/shaders/core/rendertype_clouds.vsh"));
        String atlas = java.nio.file.Files.readString(shaders.resolve("ringworld/shaders/core/ring_surface.vsh"));
        assertTrue(atlas.contains("depthMapping = ring_depth_mapping(ProjMat)"));
        assertTrue(cloud.contains("gl_Position.z = ring_cloud_clip_z(gl_Position, ProjMat)"));
        assertTrue(depth.contains("return clip.w + 2.0 * mapping.z"));
        assertTrue(depth.contains("FAR_BACKGROUND_DEPTH = 0.9999;"));

        double near = 0.05, far = 2048.0;
        double a = far / (far - near), b = -near * a;
        double join = b / (0.99995 - a);
        double tail = -0.00005 * join;
        int lostBefore = 0;
        for (double w : new double[]{16, 512, join - 1, join, join + 1, 768, 1024, 1536}) {
            double nativeDepth = a + b / w;
            double atlasBehind = Math.min(a + b / (w + 12), 1.0 + tail / (w + 12));
            if (nativeDepth > atlasBehind) lostBefore++;
            double clipZ = w <= join ? (2.0 * nativeDepth - 1.0) * w : w + 2.0 * tail;
            double windowDepth = (clipZ / w + 1.0) * 0.5;
            assertEquals(Math.min(nativeDepth, 1.0 + tail / w), windowDepth, 1.0e-12);
            assertTrue(windowDepth < atlasBehind);
        }
        assertTrue(lostBefore > 0);
    }

    @Test void matchesRendererCellAtWrapAndFractionalTick() {
        // Build an exact renderer X boundary and a Y value just below the next cell.
        double x = -(double)(100.75F * 0.03F);
        RingCloudShaderState.updateOffsets(100.75F, x, 128.33, -0.33F * 12.0, 128F);
        assertEquals(0F, RingCloudShaderState.cellX());
        assertEquals(0F, RingCloudShaderState.cellZ());
        assertEquals(4F + (0.33F - ((float)128.33 - 128F)), RingCloudShaderState.cellY());
    }

    @Test void negativeCameraAndLongRunningRendererKeepTheSameCell() {
        float ticks = 1_234_567.5F;
        double drift = ticks * 0.03F;
        RingCloudShaderState.updateOffsets(ticks, -24576.75 - drift, 137.0, -24576.0, 128F);
        assertEquals(0.9375F, RingCloudShaderState.cellX());
        assertEquals((-9.0F + 0.33F) + 12.0F, RingCloudShaderState.cellY());
        assertEquals(0.33F, RingCloudShaderState.cellZ());
    }
}
