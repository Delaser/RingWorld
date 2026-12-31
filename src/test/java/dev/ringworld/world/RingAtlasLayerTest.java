package dev.ringworld.world;

import java.nio.file.Path;
import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RingAtlasLayerTest {
    private final RingGeometry geometry = new RingGeometry(128, 2048);

    @Test void suspendedPlanksCoverEveryColumnButOrdinarySupportsStaySparse() {
        int ordinary = 0;
        for (int x = -7; x <= 8; x++) for (int z = -102; z <= -92; z++) {
            for (int top : new int[]{173, 174}) {
                int selected = RingAtlasColumnSurface.select(top, -64, y -> y >= 173
                        ? RingAtlasColumnSurface.Material.BUILT : y > 151
                        ? RingAtlasColumnSurface.Material.AIR : RingAtlasColumnSurface.Material.TERRAIN);
                assertEquals(151, selected);
                assertTrue(RingAtlasDeck.samplesLayer(x, z, top - selected));
            }
            if (RingAtlasDeck.samplesLayer(x, z, 0)) {
                ordinary++;
                assertTrue((x & 1) != 0 && (z & 1) != 0);
            }
            assertFalse(RingAtlasDeck.samplesLayer(x, z, -1));
        }
        assertEquals(8 * 5, ordinary);
    }

    @Test void detachedDecksPreserveBothFacesAndRejectUnrepresentableGaps() {
        for (int gap = 2; gap <= 95; gap++) for (int h = 1; h <= (gap <= 31 ? 16 : 8); h++) {
            for (int palette : new int[]{8, 11, 13, 21}) {
                int word = (short)RingAtlasDeck.encode(gap, h, palette, false);
                assertTrue(word < 0);
                assertEquals(gap, RingAtlasDeck.gap(word));
                assertEquals(h, RingAtlasDeck.thickness(word));
                assertEquals(palette, RingAtlasDeck.palette(word));
                if (gap <= 31) assertEquals(0x8000 | palette << 9 | (h - 1) << 5 | gap, word & 65535);
            }
        }
        assertEquals(0, RingAtlasDeck.encode(96, 1, 11, false));
        assertEquals(0, RingAtlasDeck.encode(32, 9, 11, false));
        assertEquals(0, RingAtlasDeck.encode(1, 2, 11, false));
        assertEquals(21, RingAtlasDeck.palette(RingAtlasDeck.encode(53, 2, 11, true)));
    }

    @Test void pierUsesItsMeasuredDepthWithoutChangingTreeAndDeckWords() {
        for (int depth = 8; depth <= 128; depth++) {
            int support = RingAtlasDeck.support(depth, true);
            assertTrue(RingAtlasDeck.isSupport(support));
            assertEquals(0, RingAtlasDeck.gap(support));
            assertEquals(depth, RingAtlasDeck.thickness(support));
            assertEquals(21, RingAtlasDeck.palette(support));
        }
        assertEquals(0, RingAtlasDeck.support(7, false));
        assertEquals(0, RingAtlasDeck.support(129, false));
        assertFalse(RingAtlasDeck.isSupport(0));
        assertFalse(RingAtlasDeck.isSupport(0x022c));
        assertFalse(RingAtlasDeck.isSupport(RingAtlasDeck.encode(64, 1, 11, false)));
    }

    @Test void editsSurviveDiskWireAndMediumDownsampling(@TempDir Path dir) throws Exception {
        var source = new RingTerrainAtlas(geometry, 92, 1);
        for (int z = 0; z < source.rows(); z++) for (int x = 0; x < source.columns(); x++)
            source.putCell(x, z, 64, 0x85714a);
        int span = 0x820a;
        long fingerprint = source.contentFingerprint();
        var old = source.snapshot();
        source.putCell(1, 1, 64, 0x85714a, 4, 0x64523a, 3, span);
        assertNotEquals(fingerprint, source.contentFingerprint());
        assertEquals(0, old.cellLayer(1, 1));
        assertEquals(span, RingLodQuality.MEDIUM.displaySnapshot(source).cellLayer(0, 0));
        var client = new RingTerrainAtlas(geometry, 92, 1);
        assertTrue(client.applyTile(0, 0, source.encodeTile(0, 0)));
        assertFalse(client.applyTile(0, 0, source.encodeTile(0, 0)));
        var file = dir.resolve("atlas.gz");
        client.save(file);
        var restored = RingTerrainAtlas.load(file, geometry, 92);
        assertEquals(span, restored.cellLayer(1, 1));
        assertEquals(client.contentFingerprint(), restored.contentFingerprint());
        assertEquals(0x85714a, restored.cellColor(1, 1));
        assertEquals(0x64523a, restored.cellSideColor(1, 1));
        assertEquals(3, restored.cellWaterCoverage(1, 1));
        long mesh = restored.surfaceHeightFingerprint();
        restored.putCell(1, 1, 64, 0x85714a, 4, 0x64523a, 3);
        assertNotEquals(mesh, restored.surfaceHeightFingerprint());
        assertEquals(0, restored.cellLayer(1, 1));
    }

    @Test void layerDrawsCloseAcrossWrapAndStayInsideTheAllocatedBuffer() {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            boolean cap = z > 18 && z < 30 && (x < 6 || x > atlas.columns() - 6);
            atlas.putCell(x, z, 70, 0x67605b, 0, 0x67605b, 0, cap ? 0x820a : 0);
        }
        var profile = RingLodQuality.MEDIUM.profile(geometry, 192);
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 80, 16, RingWallStyle.DEFAULT, 0L, profile, true);
        int[] counts = {0, 0};
        var levels = new java.util.HashSet<Integer>();
        mesh.emitTriangles((x, y, z, u, v) -> {
            counts[0]++;
            if (Math.abs(v) >= 4f) {
                levels.add(decodeFloor(v));
            }
            if (u == RingLayerBand.CAP) {
                counts[1]++;
                int level = (int)Math.round(geometry.physicalCenterY() - Math.hypot(x, y));
                levels.add(level);
            }
        });
        // The gap is ten blocks. Its only faces are the ground, soffit, and deck.
        assertEquals(java.util.Set.of(70, 80, 81), levels);
        int[] offsets = mesh.layerOffsets();
        assertNotNull(offsets);
        assertEquals(mesh.vertexCount(), counts[0]);
        assertEquals(counts[1], mesh.vertexCount() - offsets[0]);
        assertTrue(offsets[1] > offsets[0]);
        assertTrue(offsets[mesh.segments()] > offsets[mesh.segments()-1]);
        for (int i = 1; i < offsets.length; i++) assertTrue(offsets[i] >= offsets[i-1]);
        assertEquals(mesh.vertexCount(), offsets[mesh.segments()]);
    }

    @Test void capTextureCoordinatesStayContinuousAcrossWrapWithoutUsingFloorTags() {
        for (boolean deck : new boolean[]{true, false}) {
            var atlas = new RingTerrainAtlas(geometry, 92, 2);
            for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
                boolean cap = z > 18 && z < 30 && (x < 6 || x > atlas.columns() - 6);
                atlas.putCell(x, z, deck ? 70 : 81, 0x345634, 0, 0x456745, 0,
                        cap ? (deck ? 0x820a : 0x020a) : 0);
            }
            var profile = RingLodQuality.MEDIUM.profile(geometry, 192);
            var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 80, 16, RingWallStyle.DEFAULT, 0L, profile, true);
            var seam = new java.util.HashSet<Float>();
            var ends = new java.util.HashSet<Boolean>();
            float[] triangle = new float[3];
            int[] n = {0};
            mesh.emitTriangles((x, y, z, u, v) -> {
                if (u != RingLayerBand.CAP) return;
                assertTrue(Math.abs(v) < 4f);
                boolean underside = v > 1.5f;
                ends.add(underside);
                if (!underside) assertEquals(deck, v < -0.5f);
                float uv = v + (underside ? -2f : v < -0.5f ? 2f : 0f);
                float start = -0.5f / mesh.segments();
                assertTrue(uv >= start && uv <= 1f + start);
                double angle = Math.atan2(x, -y);
                double unwrapped = angle / (2 * Math.PI) + Math.rint(uv - angle / (2 * Math.PI));
                assertEquals(uv, unwrapped, 1.0e-6);
                if (Math.abs(angle + Math.PI / mesh.segments()) < 1e-6) seam.add(uv);
                int i = n[0]++ % 3;
                triangle[i] = uv;
                if (i == 2) {
                    for (int j = 0; j < 3; j++) {
                        assertTrue(Math.abs(uv - triangle[j]) <= 1f / mesh.segments() + 1e-6f);
                    }
                }
            });
            assertEquals(java.util.Set.of(true, false), ends);
            float start = -0.5f / mesh.segments();
            assertEquals(java.util.Set.of(start, 1f + start), seam);
        }
    }

    @Test void singleCrownStraddlesItsOwnGroundAnchorAcrossTheSeam() {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        // The odd X sample closest to zero is in the last column.
        atlas.putCell(atlas.columns() - 1, 31, 80, 0x226622, 0, 0x226622, 0, 0x0206);
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 64, 0,
                RingWallStyle.DEFAULT, 0L, RingLodQuality.MEDIUM.profile(geometry, 64), true);
        var xs = new java.util.HashSet<Integer>();
        var zs = new java.util.HashSet<Float>();
        mesh.emitTriangles((x, y, z, u, v) -> {
            if (u != RingLayerBand.CAP) return;
            xs.add((int)Math.round(Math.atan2(x, -y) * geometry.radius()));
            zs.add(z);
        });
        assertEquals(java.util.Set.of(-2, 2), xs);
        float centre = (geometry.minWidthZ() + geometry.maxWidthZ()) * 0.5f;
        float half = (geometry.maxWidthZ() - geometry.minWidthZ()) * 0.5f / mesh.bands();
        assertEquals(java.util.Set.of(centre - half, centre + half), zs);
    }

    @Test void shadeCountsOnlyNearbyOccupiedHeightsAcrossTheWrapAndPreservesDecks() {
        int[] open = firstCapColors(0, false);
        int[] screened = firstCapColors(84, false);
        int[] detached = firstCapColors(94, false);
        assertEquals(RingSurfaceLod.applyTextureLuminance(0x609060, 0.90), open[0]);
        assertTrue(open[0] > screened[0]);
        assertArrayEquals(open, detached);
        assertEquals(RingSurfaceLod.applyTextureLuminance(0x609060, 0.68), open[6]);
        for (int i = 6; i < open.length; i++) assertEquals(open[6], open[i]);
        for (int color : firstCapColors(84, true)) assertEquals(MapColor.GRASS.col, color);
        assertEquals(0x264075, RingSurfaceMesh.coveredFloorColor(MapColor.WATER.col));
        assertEquals(RingSurfaceLod.applyTextureLuminance(MapColor.STONE.col, 0.52),
                RingSurfaceMesh.coveredFloorColor(MapColor.STONE.col));
    }

    private int[] firstCapColors(int westHigh, boolean deck) {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        int last = atlas.columns() - 1;
        if (westHigh > 0) atlas.putCell(last - 2, 31, westHigh, 0x445566, 0, 0x445566, 0,
                0x0206 | (3 << 5));
        atlas.putCell(last, 31, deck ? 73 : 80, 0x609060, 0, 0x609060, 0,
                (deck ? 0x8000 : 0) | (MapColor.GRASS.id << 9) | 6);
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 64, 0,
                RingWallStyle.DEFAULT, 0L, RingLodQuality.MEDIUM.profile(geometry, 64), true);
        int[] colors = new int[36];
        mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
            int color = -1;
            int index;
            @Override public void sideColor(int rgb) { color = rgb; }
            @Override public void vertex(float x, float y, float z, float u, float v) {
                if (u == RingLayerBand.CAP && index < colors.length) colors[index++] = color;
            }
        });
        return colors;
    }

    @Test void stackedCapsKeepTheirOwnHeightsAndOnlyExposeOpenSidesAtWrap() {
        assertSides(80, 84, 80, 84);
        assertSides(80, 84, 80, 82, "82-84");
        assertSides(80, 88, 82, 85, "80-82", "85-88");
        assertSides(80, 84, 82, 86, "80-82", "84-86");
        assertSides(80, 82, 88, 92, "80-82", "88-92");
    }

    private void assertSides(int westLow, int westHigh, int eastLow, int eastHigh, String... exposed) {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        // Two neighbouring owners at the last and first X segments, centre band.
        int last = atlas.columns() - 1;
        atlas.putCell(last - 2, 31, westHigh, 0x226622, 0, 0x226622, 0,
                0x0206 | ((westHigh - westLow - 1) << 5));
        atlas.putCell(last, 31, eastHigh, 0x336633, 0, 0x336633, 0,
                0x0206 | ((eastHigh - eastLow - 1) << 5));
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 64, 0,
                RingWallStyle.DEFAULT, 0L, RingLodQuality.MEDIUM.profile(geometry, 64), true);
        int[] heights = new int[6], count = {0};
        boolean[] seam = {true};
        var sides = new java.util.ArrayList<String>();
        var levels = new java.util.ArrayList<Integer>();
        mesh.emitTriangles((x, y, z, u, v) -> {
            if (u != RingLayerBand.CAP) return;
            int k = count[0]++ % 6;
            heights[k] = (int)Math.round(geometry.physicalCenterY() - Math.hypot(x, y));
            if (Math.abs(Math.atan2(x, -y) + Math.PI / mesh.segments()) > 1e-6) seam[0] = false;
            if (k == 5) {
                java.util.Arrays.sort(heights);
                if (heights[0] == heights[5]) levels.add(heights[0]);
                if (seam[0]) sides.add(heights[0] + "-" + heights[5]);
                seam[0] = true;
            }
        });
        java.util.Collections.sort(sides);
        assertEquals(java.util.List.of(exposed), sides);
        assertEquals(java.util.List.of(eastHigh, eastLow, westHigh, westLow), levels);
        assertEquals((10 + exposed.length) * 6, count[0]);
        assertEquals(mesh.vertexCount(), mesh.layerOffsets()[mesh.segments()]);
        assertEquals(count[0], mesh.vertexCount() - mesh.layerOffsets()[0]);
    }

    @Test void cpuDrawsAllVisibleLayerFacesAtEveryStandardViewDistance() {
        for (int chunks = 2; chunks <= 32; chunks++) {
            var profile = RingLodQuality.MEDIUM.profile(geometry, chunks * 16);
            double start = profile.proxyFadeStartBlocks();
            double span = Math.max(288.0, profile.liveFadeEndBlocks() * 1.4 - start);
            assertTrue(start + span * RingLayerBand.MAX_BAND <= RingLayerBand.drawRangeBlocks(chunks));
            for (float width = 0.5f; width <= 2.0f; width += 0.125f) {
                float shaderStart = (float)start;
                float shaderSpan = Math.max(288.0f, (float)profile.liveFadeEndBlocks() * 1.4f - shaderStart);
                double bound = RingLayerBand.drawRangeBlocks(chunks, width);
                assertTrue(shaderStart + width * shaderSpan <= bound);
                assertTrue(bound <= start + width * span + 1.001);
            }
        }
    }

    @Test void shortViewKeepsSeparateCrownsAndNarrowBandsRetireEarly() {
        assertTrue(RingLayerBand.drawRangeBlocks(4) > 600);
        assertTrue(RingLayerBand.drawRangeBlocks(32, 0.5f) < 550);
        assertTrue(RingLayerBand.drawRangeBlocks(32) < 1120);
    }

    @Test void concealedGroundCorrectsVegetationAndWaterButKeepsSolidSwatches() {
        assertEquals(RingSurfaceLod.applyTextureLuminance(MapColor.GRASS.col, 147.0 / 255),
                RingSurfaceMesh.floorMapColor(MapColor.GRASS.col));
        assertEquals(RingSurfaceLod.applyTextureLuminance(MapColor.PLANT.col, 144.0 / 255),
                RingSurfaceMesh.floorMapColor(MapColor.PLANT.col));
        assertEquals(0x264075, RingSurfaceMesh.floorMapColor(MapColor.WATER.col));
        for (var material : new MapColor[]{MapColor.STONE, MapColor.SAND, MapColor.WOOD}) {
            assertEquals(material.col, RingSurfaceMesh.floorMapColor(material.col));
        }
    }

    private static int decodeFloor(float v) {
        return (int)Math.floor(v * 0.5) - (v < 0 ? -2 : 2);
    }

    @Test void splitFloorPreservesTextureAndNeverAliasesARimMarker() {
        for (int y = -64; y < 320; y++) {
            for (float v : new float[]{0f, 0.012345f, 0.5f, 0.99999f, 1f}) {
                float packed = RingLayerBand.groundV(y, v);
                assertTrue(Math.abs(packed) >= 4f);
                assertEquals(y, decodeFloor(packed));
                assertEquals(v, packed - 2 * Math.floor(packed * 0.5), 0.000031);
            }
        }
    }

    @Test void forestTransitionUsesOneContinuousGroundAcrossSteepFacesAndWrap() {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            // Alternating crowns, some with stored ground and some with stored roof.
            boolean tree = z > 8 && z < 52 && (x % 8 != 3);
            boolean floor = x % 4 == 1;
            int y = tree && !floor ? 95 : 81;
            int span = tree ? (floor ? 0x8000 : 0) | 0x022c : 0; // 2 thick, 12 air
            atlas.putCell(x, z, y, 0x335533, 0, 0x554433, 0, span);
        }
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 96, 160,
                RingWallStyle.DEFAULT, 0L, RingLodQuality.MEDIUM.profile(geometry, 256), true);
        int[] seen = new int[2];
        var floors = new java.util.HashMap<java.util.List<Float>, Integer>();
        int capStart = mesh.segments() * (mesh.bands() * 6 + 84);
        mesh.emitTriangles((x, y, z, u, v) -> {
            int vertex = seen[0]++;
            if (vertex >= capStart) {
                assertEquals(RingLayerBand.CAP, u);
                return;
            }
            if (vertex >= mesh.segments() * mesh.bands() * 6) return;
            assertTrue(Math.abs(u) < 4f, "ground must never use a discard tag");
            int floor = Math.abs(v) >= 4f ? decodeFloor(v) : Integer.MIN_VALUE;
            if (floor != Integer.MIN_VALUE) {
                assertEquals(81, floor);
                seen[1]++;
            }
            var key = java.util.List.of(x, y, z);
            Integer previous = floors.putIfAbsent(key, floor);
            if (previous != null) assertEquals(previous.intValue(), floor);
        });
        assertEquals(capStart, mesh.layerOffsets()[0]);
        assertTrue(seen[1] > 1000);
        assertEquals(mesh.segments() * (mesh.bands() + 1), floors.size());
        assertEquals(mesh.vertexCount(), seen[0]);
    }
    @Test void signedGroundIntervalsPreserveBothTextureEndpointsAndRimMarkers() {
        for (int y : new int[]{-64, -1, 0, 319}) for (float v : new float[]{0f, .375f, 1f}) {
            float packed = RingLayerBand.groundV(y, v);
            assertTrue(Math.abs(packed) >= 4f);
            float offset = 2f * (float)Math.floor(packed * .5f);
            assertEquals(y, offset * .5f - Math.signum(offset) * 2f);
            assertEquals(v, packed - offset);
        }
    }

    @Test void splitSamplesShareOneBaseAcrossSteepFacesAndTheWrappedColumn() {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            // Alternating stored floor and stored roof. Both describe the same
            // negative floor with one block of roof and 28 blocks of air.
            boolean split = z > 18 && z < 30 && (x < 6 || x > atlas.columns() - 6);
            boolean storeFloor = (x & 1) == 0;
            int span = split ? (storeFloor ? 0x821c : 0x021c) : 0;
            atlas.putCell(x, z, split ? (storeFloor ? -12 : 17) : 64, 0x67605b, 0, 0x67605b, 0, span);
        }
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 80, 16, RingWallStyle.DEFAULT, 0L,
                RingLodQuality.MEDIUM.profile(geometry, 192), true);
        var incidents = new java.util.HashMap<String, Integer>();
        int[] seam = {0};
        mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
            float intrinsicX;
            @Override public void intrinsic(float x, float y, float z) { intrinsicX = x; }
            @Override public void vertex(float x, float y, float z, float u, float v) {
                if (Math.abs(v) < 4) return;
                assertEquals(-12, (int)Math.floor(v * .5) + 2);
                if (intrinsicX == 0) seam[0]++;
                incidents.merge(intrinsicX + "/" + z, 1, Integer::sum);
            }
        });
        assertTrue(seam[0] > 0);
        incidents.values().forEach(count -> assertEquals(6, count.intValue()));
    }

    @Test void disjointRoofsKeepSeparateEdgesAcrossTheSeam() {
        var atlas = new RingTerrainAtlas(geometry, 92, 2);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            // Identical floor, one-block roof with either 3 or 25 blocks of air below.
            int span = z > 18 && z < 30 ? (x < 6 ? 0x8203 : x >= atlas.columns() - 6 ? 0x8219 : 0) : 0;
            atlas.putCell(x, z, 70, 0x67605b, 0, 0x67605b, 0, span);
        }
        var mesh = RingSurfaceMesh.build(geometry, atlas, true, 64, 80, 16, RingWallStyle.DEFAULT, 0L,
                RingLodQuality.MEDIUM.profile(geometry, 192), true);
        int[] triangle = new int[3];
        int[] vertices = {0};
        var levels = new java.util.HashSet<Integer>();
        mesh.emitTriangles((x, y, z, u, v) -> {
            if (u < RingLayerBand.CAP) return;
            int height = (int)Math.round(geometry.physicalCenterY() - Math.hypot(x, y));
            levels.add(height);
            triangle[vertices[0]++ % 3] = height;
            if (vertices[0] % 3 == 0) {
                for (int h : triangle) assertTrue(Math.abs(h - height) <= 1, "triangle joins disjoint roofs");
            }
        });
        assertEquals(java.util.Set.of(73, 74, 95, 96), levels);
        assertEquals(mesh.vertexCount() - mesh.layerOffsets()[0], vertices[0]);
    }
}
