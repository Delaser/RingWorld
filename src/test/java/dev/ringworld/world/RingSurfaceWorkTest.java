package dev.ringworld.world;

import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfaceWorkTest {
    @Test
    void directHighAtTheSourceLimitRefreshesPixelsAndMeshKeysAcrossTheSeam() {
        var source = terrain(77);
        var work = new RingSurfaceWork(source.cellCount() / 2, 0);
        var first = compare(work, source, RingLodQuality.HIGH);
        assertTrue(work.retains(first));
        int[] original = first.pixels().clone();
        source.putCell(1039, 127, 95, 0x112233, 15, 0x556677, 0, 0x0244);
        source.putCell(0, 0, 59, 0x003366, 9, 0x123456, 15);
        var edited = compare(work, source, RingLodQuality.HIGH);
        assertTrue(edited.updatedTexels() > 0 && edited.updatedTexels() < source.cellCount() / 10);
        assertNotNull(work.meshInput(edited, 147456, -1, null));
        assertArrayEquals(original, first.pixels());
        assertEquals(0, compare(work, source, RingLodQuality.HIGH).updatedTexels());
    }

    @Test
    void directHighAllowanceStillRequiresCompleteAlignedDataInsideTheSourceLimit() {
        var source = terrain(77);
        int limit = source.cellCount() / 2;
        int w = source.columns(), h = source.rows();
        var smaller = new RingSurfaceWork(limit - 1, 0);
        assertFalse(smaller.retains(smaller.prepare(source.snapshot(), RingLodQuality.HIGH, w, h, null)));
        var work = new RingSurfaceWork(limit, 0);
        assertFalse(work.retains(work.prepare(source.snapshot(), RingLodQuality.HIGH, w - 1, h, null)));
        assertFalse(work.retains(work.prepare(source.snapshot(), RingLodQuality.MEDIUM, w, h, null)));
        assertTrue(work.retains(work.prepare(source.snapshot(), RingLodQuality.HIGH, w, h, null)));
        source.invalidateCell(0, 0);
        assertFalse(work.retains(work.prepare(source.snapshot(), RingLodQuality.HIGH, w, h, null)));
    }

    @Test
    void streamingScratchOverwritesMissingCellsAndNeverAliasesCompletedFrames() {
        var source = new RingTerrainAtlas(new RingGeometry(128, 1040), 77, 1);
        var preview = new RingTerrainPreview(77, 1, 1, new int[]{0x562814}, new short[]{15});
        for (int w : new int[]{1040, 520, 130}) {
            int h = source.rows();
            var work = new RingSurfaceWork(0, (long)w * h);
            var quality = RingLodQuality.MEDIUM;
            var first = work.prepare(source.snapshot(), quality, w, h, null);
            assertFalse(work.retains(first));
            source.putCell(0, 0, 109, 0x224466);
            source.putCell(1039, 127, 31, 0x885522);
            var next = work.prepare(source.snapshot(), quality, w, h, preview);
            assertSame(first.pixels(), next.pixels());
            assertArrayEquals(RingSurfacePixels.build(source, source, w, h, preview), next.pixels());
            source.invalidateCell(0, 0);
            source.invalidateCell(1039, 127);
            var blank = work.prepare(source.snapshot(), quality, w, h, null);
            assertSame(next.pixels(), blank.pixels());
            assertArrayEquals(RingSurfacePixels.build(source, source, w, h, null), blank.pixels());

            var full = work.prepare(terrain(77), quality, w, h, null);
            assertNotSame(blank.pixels(), full.pixels());
            var restarted = work.prepare(source.snapshot(), quality, w, h, preview);
            assertNotSame(blank.pixels(), restarted.pixels());
            assertNotSame(full.pixels(), restarted.pixels());
        }
    }

    @Test
    void stagingBudgetAndIncrementalFramesKeepTheirOwnership() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1040), 77, 1);
        int cells = a.cellCount();
        for (var work : new RingSurfaceWork[]{new RingSurfaceWork(0, cells - 1),
                new RingSurfaceWork(cells, cells), new RingSurfaceWork(0, 0)}) {
            var first = work.prepare(a.snapshot(), RingLodQuality.HIGH, 1040, 128, null);
            var expected = first.pixels().clone();
            a.putCell(0, 0, 65, 0x118844);
            var next = work.prepare(a.snapshot(), RingLodQuality.HIGH, 1040, 128, null);
            assertNotSame(first.pixels(), next.pixels());
            assertArrayEquals(expected, first.pixels());
            a.invalidateCell(0, 0);
        }
    }

    private static RingTerrainAtlas terrain(long hash) {
        var g = new RingGeometry(128, 1040);
        var a = new RingTerrainAtlas(g, hash, 1);
        for (int z = 0; z < a.rows(); z++) for (int x = 0; x < a.columns(); x++) {
            a.putCell(x, z, 63 + ((x + 3 * z) % 17), 0x452377 + x * 61, z & 15, 0x334455, x & 15);
        }
        return a;
    }

    private static RingSurfaceWork.Prepared compare(RingSurfaceWork work, RingTerrainAtlas a, RingLodQuality quality) {
        var actual = work.prepare(a.snapshot(), quality, a.columns(), a.rows(), null);
        var display = quality.displaySnapshot(a);
        var reference = quality == RingLodQuality.HIGH ? a : display;
        var prepared = work.prepareMeshSnapshot(actual, 7, RingWallStyle.DEFAULT.thicknessBlocks());
        assertEquals(7, prepared.renderRevision());
        assertSame(actual.display(), prepared.atlas());
        assertEquals(reference.surfaceHeightFingerprint(), prepared.heightFingerprint());
        assertEquals(reference.contentFingerprint(), actual.display().contentFingerprint());
        assertArrayEquals(RingSurfacePixels.build(reference, a, a.columns(), a.rows(), null), actual.pixels());
        return actual;
    }

    @Test
    void refreshMatchesFullRebuildAcrossPageBoundariesAndBothRims() {
        var work = new RingSurfaceWork();
        var a = terrain(7);
        var random = new Random(490);
        int size = a.columns() * a.rows();
        for (var quality : new RingLodQuality[]{RingLodQuality.MEDIUM, RingLodQuality.HIGH}) {
            var first = compare(work, a, quality);
            assertEquals(size, first.updatedTexels());
            int[] original = first.pixels().clone();
            for (int z : new int[]{0, 1, 126, 127}) {
                for (int x : new int[]{0, 1, 1023, 1024, 1038, 1039}) {
                    a.putCell(x, z, -32 + random.nextInt(240), random.nextInt(1 << 24),
                            11, 0x117763, 11, 0x8263);
                }
            }
            var rim = compare(work, a, quality);
            assertTrue(rim.updatedTexels() > 0 && rim.updatedTexels() < size / 10);
            assertArrayEquals(original, first.pixels());
            var unchanged = compare(work, a, quality);
            assertEquals(0, unchanged.updatedTexels());
            assertSame(rim.pixels(), unchanged.pixels());
            // Intermediate edits can skip an arbitrary number of display revisions.
            for (int i = 0; i < 80; i++) {
                int x = random.nextInt(a.columns()), z = random.nextInt(a.rows());
                a.putCell(x, z, random.nextInt(150), random.nextInt(1 << 24),
                        random.nextInt(16), 0x721334, random.nextInt(16));
            }
            assertTrue(compare(work, a, quality).updatedTexels() < size / 10);
        }
    }

    @Test
    void fullFallbackAfterChangesOfIdentityResolutionOrCompleteness() {
        var work = new RingSurfaceWork();
        var a = terrain(7);
        int w = a.columns(), h = a.rows();
        var quality = RingLodQuality.MEDIUM;
        compare(work, a, quality);
        a = terrain(8);
        assertEquals(w * h, compare(work, a, quality).updatedTexels());
        for (int z = 0; z < 12; z++) for (int x = 0; x < w; x++) a.putCell(x, z, 48, 0x121212);
        assertEquals(w * h, compare(work, a, quality).updatedTexels());
        var scaled = work.prepare(a.snapshot(), quality, w / 2, h / 2, null);
        assertEquals(w * h / 4, scaled.updatedTexels());
        assertArrayEquals(RingSurfacePixels.build(quality.displaySnapshot(a), a, w / 2, h / 2, null), scaled.pixels());
        assertEquals(w * h, compare(work, a, quality).updatedTexels());
        var partial = new RingTerrainAtlas(a.geometry(), a.worldHash(), 1);
        partial.putCell(19, 3, 65, 0x111212);
        var progress = work.prepare(partial.snapshot(), quality, w, h, null);
        assertEquals(w * h, progress.updatedTexels());
        assertEquals(RingSurfaceBuildSnapshot.NO_DETAILED_HEIGHT_FINGERPRINT,
                work.prepareMeshSnapshot(progress, 29, 1).heightFingerprint());
        assertArrayEquals(RingSurfacePixels.build(partial, partial, w, h, null), progress.pixels());
        assertEquals(w * h, compare(work, a, quality).updatedTexels());
    }

    @Test
    void partialStreamTracksPresenceAndPreviewAtRimsAndWrap() {
        var g = new RingGeometry(128, 1040);
        var seed = new RingTerrainPreview(77, 2, 2, new int[]{0x123456, 0x654321, 0x462508, 0x001254},
                new short[]{23, 64, 95, 119});
        var next = new RingTerrainPreview(77, 1, 1, new int[]{0x723545}, new short[]{-6});
        for (var quality : new RingLodQuality[]{RingLodQuality.HIGH, RingLodQuality.MEDIUM}) {
            var a = new RingTerrainAtlas(g, 77, 1);
            var work = new RingSurfaceWork();
            int w = a.columns(), h = a.rows();
            for (var preview : new RingTerrainPreview[]{null, seed, next}) {
                var start = work.prepare(a.snapshot(), quality, w, h, preview);
                assertEquals(w * h, start.updatedTexels());
                int[] before = start.pixels().clone();
                for (int z : new int[]{0, 1, 126, 127}) {
                    for (int x : new int[]{0, 1, 1023, 1024, 1038, 1039}) {
                        a.putCell(x, z, 102, 0x888841, 14, 0x777777, 7);
                    }
                }
                var arriving = work.prepare(a.snapshot(), quality, w, h, preview);
                assertTrue(arriving.updatedTexels() > 0 && arriving.updatedTexels() < 200);
                assertArrayEquals(RingSurfacePixels.build(a, a, w, h, preview), arriving.pixels());
                assertArrayEquals(before, start.pixels());
                assertEquals(0, work.prepare(a.snapshot(), quality, w, h, preview).updatedTexels());
                // Invalidation leaves the old bytes behind, so presence alone must trigger shading.
                a.invalidateCell(0, 0);
                a.invalidateCell(w - 1, h - 1);
                var holes = work.prepare(a.snapshot(), quality, w, h, preview);
                assertEquals(12, holes.updatedTexels());
                assertArrayEquals(RingSurfacePixels.build(a, a, w, h, preview), holes.pixels());
            }
            assertThrows(IllegalArgumentException.class,
                    () -> work.prepare(new RingTerrainAtlas(g, 76, 1), quality, w, h, next));
            assertEquals(w * h, compare(work, terrain(77), quality).updatedTexels());
        }
    }

    @Test
    void pairedStreamAndCompleteEditsMatchFreshFramesAfterTextureLimitChanges() {
        var a = terrain(77);
        int w = a.columns() / 2, h = a.rows();
        var quality = RingLodQuality.MEDIUM;
        var seed = new RingTerrainPreview(77, 2, 2, new int[]{0x896432, 0x452167, 0x005500, 0x665588},
                new short[]{83, 91, 62, 54});
        var work = new RingSurfaceWork();
        for (boolean partial : new boolean[]{false, true}) {
            if (partial) a.invalidateCell(7, 33);
            assertEquals(2 * w * h, work.prepare(a.snapshot(), quality, w * 2, h, seed).updatedTexels());
            assertEquals(w * h, work.prepare(a.snapshot(), quality, w, h, seed).updatedTexels());
            for (int i = 0; i < 4; i++) {
                for (int z : new int[]{0, 1, 126, 127}) for (int x : new int[]{0, 1, 1023, 1024, 1038, 1039}) {
                    if (partial && (i + x) % 2 == 0) a.invalidateCell(x, z);
                    else a.putCell(x, z, -32 + i, 0x889911, z & 15, 0x124444, i);
                }
                var updated = work.prepare(a.snapshot(), quality, w, h, seed);
                assertTrue(updated.updatedTexels() > 0 && updated.updatedTexels() < w * h / 8);
                var grid = partial ? a : quality.displaySnapshot(a);
                assertEquals(grid.contentFingerprint(), updated.display().contentFingerprint());
                assertArrayEquals(RingSurfacePixels.build(grid, a, w, h, seed), updated.pixels());
            }
        }
    }

    @Test
    void lowAndIrregularGridsMatchFullSamplingAtBothRimsAndAcrossTheWrap() {
        var g = new RingGeometry(144, 1040);
        var seed = new RingTerrainPreview(99, 2, 2, new int[]{0x994411, 0x443399, 0x234567, 0x125599},
                new short[]{-16, 20, 92, 178});
        for (int step : new int[]{1, 2, 4, 8, 16}) {
            var a = new RingTerrainAtlas(g, 99, step);
            for (int z = 0; z < a.rows(); z++) for (int x = 0; x < a.columns(); x++)
                a.putCell(x, z, 63 + (x * 3 - z) % 23, 0x248136 + 197 * z, x & 15, 0x663344, z & 15);
            for (var quality : RingLodQuality.values()) {
                var work = new RingSurfaceWork();
                int w = 283, h = 107;
                for (boolean partial : new boolean[]{false, true}) {
                    if (partial) a.invalidateCell(1, 2);
                    var preview = partial ? seed : null;
                    var first = work.prepare(a.snapshot(), quality, w, h, preview);
                    assertEquals(w * h, first.updatedTexels());
                    int[] retained = first.pixels().clone();
                    for (int i = 0; i < 3; i++) {
                        int x = i == 0 ? 0 : i == 1 ? a.columns() - 1 : a.columns() / 2;
                        int z = i == 0 ? 0 : i == 1 ? a.rows() - 1 : a.rows() / 2;
                        if (partial && i != 2) a.invalidateCell(x, z);
                        else a.putCell(x, z, i * 19 - 37, 0x643517 + quality.ordinal() + (partial ? 16 : 0),
                                i + 3, 0x789888, 14 - i, 0x0207);
                        var actual = work.prepare(a.snapshot(), quality, w, h, preview);
                        assertTrue(actual.updatedTexels() > 0 && actual.updatedTexels() < w * h);
                        var display = !partial && quality.sampleStep() > step ? quality.displaySnapshot(a) : a;
                        assertEquals(display.contentFingerprint(), actual.display().contentFingerprint());
                        assertArrayEquals(RingSurfacePixels.build(display, a, w, h, preview), actual.pixels(),
                                quality + " step " + step + ", partial " + partial + ", edit " + i);
                    }
                    assertArrayEquals(retained, first.pixels());
                    assertEquals(0, work.prepare(a.snapshot(), quality, w, h, preview).updatedTexels());
                    a.putCell(1, 2, 64, 0x224411);
                    a.putCell(0, 0, 50, 0x0000aa);
                    a.putCell(a.columns() - 1, a.rows() - 1, 48, 0xaaaa00);
                }
            }
        }
    }

    @Test
    void cappedHighKeepsAnIsolatedLampAndWaterAtEveryPositionInTheLastTexel() {
        var source = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        for (int z = 0; z < source.rows(); z++)
            for (int x = 0; x < source.columns(); x++) source.putCell(x, z, 64, 0x404040, 0);
        for (int[] shape : new int[][]{{512, 128}, {256, 128}, {128, 128}, {341, 128}, {256, 64}}) {
            int w = shape[0], h = shape[1];
            int left = (w - 1) * source.columns() / w;
            int top = (h - 1) * source.rows() / h;
            var work = new RingSurfaceWork();
            var plain = work.prepare(source.snapshot(), RingLodQuality.HIGH, w, h, null);
            for (int z = top; z < source.rows(); z++) for (int x = left; x < source.columns(); x++) {
                var edited = source.snapshot();
                edited.putCell(x, z, 64, 0x223377, 15, 0x223377, 15);
                var lit = work.prepare(edited, RingLodQuality.HIGH, w, h, null);
                assertTrue(lit.updatedTexels() < w * h);
                int expected = RingSurfaceLod.detailTexel(edited, w - 1, h - 1, w, h, 0, true);
                assertTrue((expected >>> 24) > 0);
                assertNotEquals(0x404040, expected & 0xFFFFFF);
                assertEquals(expected, lit.pixels()[w * h - 1]);
                assertEquals(0x404040, lit.pixels()[w * (h - 1)]);
                assertArrayEquals(RingSurfacePixels.build(edited, edited, w, h, null), lit.pixels());
                var restored = work.prepare(source.snapshot(), RingLodQuality.HIGH, w, h, null);
                assertArrayEquals(plain.pixels(), restored.pixels());
            }
        }
    }

    @Test
    void crownEditsAtTheRimRefreshAcrossWrapAndReturnToPlainColor() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 19, 1);
        for (int z = 0; z < a.rows(); z++)
            for (int x = 0; x < a.columns(); x++) a.putCell(x, z, 64, 0x80A0C0, 9);
        for (var quality : RingLodQuality.values()) {
            for (int[] shape : new int[][]{{1024,128}, {512,128}, {256,128}, {237,97}}) {
                int w = shape[0], h = shape[1];
                var work = new RingSurfaceWork();
                var plain = work.prepare(a.snapshot(), quality, w, h, null);
                for (int step = 0; step < 4; step++) {
                    int layer = step == 0 || step == 1 ? 0x0244 : 0;
                    a.putCell(1023, 127, 64, 0x80A0C0, 9, 0x80A0C0, 0, layer);
                    a.putCell(0, 127, step == 1 ? 68 : 64, 0x80A0C0, 9);
                    var next = work.prepare(a.snapshot(), quality, w, h, null);
                    assertTrue(next.updatedTexels() < w * h);
                    var grid = quality == RingLodQuality.HIGH ? a : quality.displaySnapshot(a);
                    assertArrayEquals(RingSurfacePixels.build(grid, a, w, h, null), next.pixels());
                    if (step == 0) assertNotEquals(plain.pixels()[w * h - 1], next.pixels()[w * h - 1]);
                    if (step >= 2) assertArrayEquals(plain.pixels(), next.pixels());
                }
            }
        }
    }

    @Test
    void equalLengthTexturesWithDifferentShapesStartFresh() {
        var a = terrain(101);
        var work = new RingSurfaceWork();
        var low = RingLodQuality.LOW;
        work.prepare(a.snapshot(), low, 256, 128, null);
        var resized = work.prepare(a.snapshot(), low, 512, 64, null);
        assertEquals(512 * 64, resized.updatedTexels());
        assertArrayEquals(RingSurfacePixels.build(low.displaySnapshot(a), a, 512, 64, null), resized.pixels());
    }
}
