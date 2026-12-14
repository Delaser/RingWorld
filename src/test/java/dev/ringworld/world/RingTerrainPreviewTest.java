package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class RingTerrainPreviewTest {
    @Test
    void overviewUsesOnlyTheFrozenAtlasAndKeepsBothSeamEdgesAndRims() throws IOException {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2_048), 13L, 4);
        assertThrows(IllegalArgumentException.class, () -> RingTerrainPreview.fromAtlas(atlas));
        for (int z = 0; z < atlas.rows(); z++) {
            for (int x = 0; x < atlas.columns(); x++) {
                boolean water = x == 0;
                int color = water ? 0x3650ac : x == atlas.columns() - 1 ? 0xabcdef : 0x937325;
                atlas.putCell(x, z, z < 2 ? -32 : 48 + z, color, 15, 0, water ? 15 : 0, 0x8412);
            }
        }
        var snapshot = atlas.snapshot();
        atlas.putCell(0, 0, 300, 0);
        byte[] bytes = RingTerrainPreview.fromAtlas(snapshot).encode();
        assertTrue(bytes.length <= 42 * 1024);
        RingTerrainPreview decoded = RingTerrainPreview.decode(bytes);
        assertEquals(13L, decoded.worldHash());
        assertEquals(512, decoded.columns());
        assertEquals(16, decoded.rows());
        assertEquals(0, decoded.height(0, 0));
        assertEquals(79, decoded.height(511, 15)); // mean of 78 and 79
        assertEquals(RingWaterColor.tint(0x3650ac, 1.0), decoded.color(0, 0));
        assertEquals(0xabcdef, decoded.color(511, 15));
        assertEquals(0x937325, decoded.color(510, 15));
    }

    @Test
    void overviewAveragesTheFootprintAndNeverSuppliesAuthoritativeCells() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2_048), 31L, 2);
        for (int z = 0; z < atlas.rows(); z++) {
            for (int x = 0; x < atlas.columns(); x++) {
                atlas.putCell(x, z, 63 + (x & 1), (x & 1) == 0 ? 0x0c8040 : 0x184020);
            }
        }
        var overview = RingTerrainPreview.fromAtlas(atlas);
        assertEquals(0x126030, overview.color(0, 0));
        assertEquals(64, overview.height(0, 0));
        var incoming = new RingTerrainAtlas(atlas.geometry(), 31L, 2);
        incoming.putCell(0, 0, 72, 0x312f50);
        var display = RingSurfacePlaceholder.resolve(incoming, incoming.columns(), incoming.rows(), overview);
        assertEquals(0xff312f50, display.argb()[0]);
        assertEquals(0xff126030, display.argb()[1]);
        assertEquals(1, incoming.presentCount());
    }

    @Test
    void displayPreviewBlendsThePeriodicJoinAndClampsBothRims() throws IOException {
        var source = new RingTerrainPreview(99, 2, 2,
                new int[]{0xff0000, 0x0000ff, 0x00ff00, 0x00ff00},
                new short[]{0, (short)65535, 91, 91});
        byte[] raw = source.encode();
        var view = source.forDisplay();
        assertEquals(99, view.worldHash());
        assertEquals(16, view.columns());
        assertEquals(8, view.rows());
        assertEquals(0x00ff00, view.color(0, 7));
        assertEquals(91, view.height(15, 7));
        assertEquals(view.color(0, 0), view.color(7, 0));
        assertEquals(view.color(15, 0), view.color(8, 0));
        assertEquals(0, view.color(0, 0) & 0x00ff00);
        assertTrue((view.color(0, 0) & 255) > 85);
        assertTrue((view.color(0, 0) & 255) < 128);
        assertEquals(65535, view.height(15, 0) + view.height(0, 0));
        assertTrue(view.height(11, 0) > 64000);
        assertArrayEquals(raw, source.encode());
    }

    @Test
    void workerUsesTheSamePreviewForLocalPatchesAndFreshImages() {
        var geometry = new RingGeometry(128, 1024);
        var source = new RingTerrainAtlas(geometry, 31L, 1);
        var preview = new RingTerrainPreview(31L, 2, 2, new int[]{0x125508, 0x1558aa, 0x458012, 0x48a123},
                new short[]{42, 63, 24, 114});
        var worker = new RingSurfaceWork();
        var quality = RingLodQuality.MEDIUM;
        var empty = worker.prepareDisplay(source.snapshot(), quality, 1024, 128, preview);
        assertEquals(0, source.presentCount());
        assertEquals(1024 * 128, empty.updatedTexels());
        source.putCell(0, 0, 121, 0x246842, 15);
        source.putCell(1023, 127, 44, 0xdef0ac, 8);
        var changed = worker.prepareDisplay(source.snapshot(), quality, 1024, 128, preview);
        assertTrue(changed.updatedTexels() < 30);
        assertEquals(255, changed.pixels()[0] >>> 24);
        assertEquals(2, changed.display().presentCount());
        assertArrayEquals(RingSurfacePixels.build(source, source, 1024, 128, preview.forDisplay()), changed.pixels());
        var cleared = worker.prepareDisplay(source.snapshot(), quality, 1024, 128, null);
        assertEquals(1024 * 128, cleared.updatedTexels());
        assertArrayEquals(RingSurfacePixels.build(source, source, 1024, 128, null), cleared.pixels());
    }

    @Test
    void compressedRoundTripPreservesIdentityColoursAndHeights() throws IOException {
        int[] colors = {
                0x315C78, 0x526B3B, 0xB7A66A, 0xD9E3DF,
                0xA45E3B, 0x3F6136, 0x72736D, 0x6F596F
        };
        short[] heights = {48, 67, 64, 72, 76, 69, 104, 66};
        RingTerrainPreview source = new RingTerrainPreview(91L, 4, 2, colors, heights);

        RingTerrainPreview decoded = RingTerrainPreview.decode(source.encode());

        assertEquals(91L, decoded.worldHash());
        assertEquals(4, decoded.columns());
        assertEquals(2, decoded.rows());
        for (int row = 0; row < 2; row++) for (int column = 0; column < 4; column++) {
            int index = row * 4 + column;
            assertEquals(colors[index], decoded.color(column, row));
            assertEquals(Short.toUnsignedInt(heights[index]), decoded.height(column, row));
        }
    }

    @Test
    void rowCodecPreservesFormatOneAndProtectsPublicInputs() throws IOException {
        int columns = 4096, rows = 3;
        int[] rgb = new int[columns * rows];
        short[] y = new short[rgb.length];
        var random = new java.util.Random(1);
        var bytes = new java.io.ByteArrayOutputStream();
        try (var stream = new java.io.DataOutputStream(new java.util.zip.DeflaterOutputStream(bytes))) {
            stream.writeByte(1);
            stream.writeLong(457L);
            stream.writeShort(columns);
            stream.writeShort(rows);
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] = random.nextInt(1 << 24);
                y[i] = (short)random.nextInt();
                stream.writeShort(y[i]);
                stream.writeByte(rgb[i] >>> 16);
                stream.writeByte(rgb[i] >>> 8);
                stream.writeByte(rgb[i]);
            }
        }
        var preview = new RingTerrainPreview(457L, columns, rows, rgb, y);
        java.util.Arrays.fill(rgb, 0);
        java.util.Arrays.fill(y, (short)0);
        assertArrayEquals(bytes.toByteArray(), preview.encode());
        var decoded = RingTerrainPreview.decode(bytes.toByteArray());
        for (int row = 0; row < rows; row++) for (int col = 0; col < columns; col++) {
            assertEquals(preview.color(col, row), decoded.color(col, row));
            assertEquals(preview.height(col, row), decoded.height(col, row));
        }
    }

    @Test
    void rejectsTruncatedDamagedOrConcatenatedPreviews() throws IOException {
        var preview = new RingTerrainPreview(77L, 1, 1, new int[]{0x1B6868}, new short[]{-1});
        byte[] bytes = preview.encode();
        assertEquals(65535f, RingTerrainPreview.decode(bytes).height(0, 0));
        assertThrows(IOException.class, () -> RingTerrainPreview.decode(
                java.util.Arrays.copyOf(bytes, bytes.length - 1)));
        assertThrows(IOException.class, () -> RingTerrainPreview.decode(
                java.util.Arrays.copyOf(bytes, bytes.length + 1)));
        var joined = java.util.Arrays.copyOf(bytes, 2 * bytes.length);
        System.arraycopy(bytes, 0, joined, bytes.length, bytes.length);
        assertThrows(IOException.class, () -> RingTerrainPreview.decode(joined));
        bytes[bytes.length - 1] ^= 1;
        assertThrows(IOException.class, () -> RingTerrainPreview.decode(bytes));
    }

    @Test
    void rejectsEmptyOrWrongWorldPreview() throws IOException {
        RingTerrainPreview preview = new RingTerrainPreview(
                7L, 1, 1, new int[]{0x123456}, new short[]{70});
        assertThrows(IOException.class, () -> RingTerrainPreview.decode(new byte[0]));

        RingTerrainAtlas atlas = new RingTerrainAtlas(new RingGeometry(128, 2_048), 8L);
        assertThrows(IllegalArgumentException.class,
                () -> RingSurfacePlaceholder.resolve(atlas, 16, 8, preview));
    }

    @Test
    void seedPreviewFlavoursUnknownCellsWhileRealAtlasCellsWin() {
        RingGeometry geometry = new RingGeometry(128, 2_048);
        RingTerrainAtlas atlas = new RingTerrainAtlas(geometry, 31L);
        RingTerrainPreview preview = new RingTerrainPreview(
                31L, 2, 1, new int[]{0x315C78, 0xB7A66A}, new short[]{48, 66});

        RingSurfacePlaceholder.Surface initial = RingSurfacePlaceholder.resolve(
                atlas, 4, 1, preview);
        assertEquals(0xFF315C78, initial.argb()[0]);
        assertEquals(0xFFB7A66A, initial.argb()[3]);
        assertEquals(48.0F, initial.heights()[0]);
        assertEquals(66.0F, initial.heights()[3]);

        atlas.putCell(0, 0, 91, 0x123456);
        RingSurfacePlaceholder.Surface withRealCell = RingSurfacePlaceholder.resolve(
                atlas, atlas.columns(), atlas.rows(), preview);
        assertEquals(0xFF123456, withRealCell.argb()[0]);
        assertEquals(91.0F, withRealCell.heights()[0]);
        assertEquals(0xFF315C78, withRealCell.argb()[1],
                "a generated cell must not smear into the seed preview");
    }

    @Test
    void centeredDisplayPlacesTheCanonicalSeamInTheMiddle() {
        RingTerrainPreview preview = new RingTerrainPreview(
                17L, 8, 1,
                new int[]{0, 1, 2, 3, 4, 5, 6, 7},
                new short[]{0, 1, 2, 3, 4, 5, 6, 7});

        int[] displayed = new int[preview.columns()];
        for (int displayColumn = 0; displayColumn < displayed.length; displayColumn++) {
            displayed[displayColumn] = preview.centeredSeamSourceColumn(displayColumn);
        }

        assertArrayEquals(new int[]{4, 5, 6, 7, 0, 1, 2, 3}, displayed);
        assertEquals(7, displayed[displayed.length / 2 - 1]);
        assertEquals(0, displayed[displayed.length / 2]);
        assertThrows(IndexOutOfBoundsException.class,
                () -> preview.centeredSeamSourceColumn(-1));
        assertThrows(IndexOutOfBoundsException.class,
                () -> preview.centeredSeamSourceColumn(preview.columns()));
    }
}
