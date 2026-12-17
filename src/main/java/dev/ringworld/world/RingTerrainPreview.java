package dev.ringworld.world;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** Coarse surface colours from a seed or a completed world shown until authoritative Atlas cells arrive. */
public final class RingTerrainPreview {
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_COLUMNS = 4_096;
    public static final int MAX_ROWS = 64;
    public static final int MAX_COMPRESSED_BYTES = 2 * 1_024 * 1_024;
    private static final int CELL_BYTES = Short.BYTES + 3;
    private static final int MAX_CELLS = MAX_COLUMNS * MAX_ROWS;

    private final long worldHash;
    private final int columns;
    private final int rows;
    private final int[] colors;
    private final short[] heights;

    public RingTerrainPreview(long worldHash, int columns, int rows,
                              int[] colors, short[] heights) {
        this(worldHash, columns, rows, colors, heights, true);
    }

    private RingTerrainPreview(long worldHash, int columns, int rows, int[] colors, short[] heights, boolean copy) {
        if (columns <= 0 || rows <= 0 || columns > MAX_COLUMNS || rows > MAX_ROWS) {
            throw new IllegalArgumentException("invalid terrain-preview dimensions");
        }
        int cells = Math.multiplyExact(columns, rows);
        if (cells > MAX_CELLS || colors.length != cells || heights.length != cells) {
            throw new IllegalArgumentException("terrain-preview cell data does not match dimensions");
        }
        this.worldHash = worldHash;
        this.columns = columns;
        this.rows = rows;
        this.colors = copy ? colors.clone() : colors;
        this.heights = copy ? heights.clone() : heights;
    }

    /**
     * A complete world's cold download otherwise starts with a grey ring.
     * Sample a read-only snapshot on the preview worker. Four taps per axis
     * retain narrow shores and bound the work at 131,072 source samples,
     * independent of ring size. The existing preview height is unsigned.
     */
    public static RingTerrainPreview fromAtlas(RingTerrainAtlas snapshot) {
        if (!snapshot.isComplete()) throw new IllegalArgumentException("incomplete preview source");
        int width = Math.min(snapshot.columns(), RingTerrainPreviewStage.CURRENT.colorColumns());
        int height = Math.min(snapshot.rows(), RingTerrainPreviewStage.CURRENT.colorRows());
        int[] rgb = new int[width * height];
        short[] elevation = new short[rgb.length];
        int[] columns = new int[4 * width];
        for (int i = 0; i < columns.length; i++) {
            columns[i] = sampleIndex(i, columns.length, snapshot.columns());
        }
        for (int z = 0; z < height; z++) {
            for (int x = 0; x < width; x++) {
                int r = 0, g = 0, b = 0, y = 0;
                for (int dz = 0; dz < 4; dz++) {
                    int row = sampleIndex(4 * z + dz, 4 * height, snapshot.rows());
                    for (int dx = 0; dx < 4; dx++) {
                        int column = columns[4 * x + dx];
                        int color = snapshot.surfaceTexel(row * snapshot.columns() + column, 0);
                        r += color >>> 16 & 255;
                        g += color >>> 8 & 255;
                        b += color & 255;
                        y += snapshot.cellHeight(column, row);
                    }
                }
                int i = z * width + x;
                rgb[i] = ((r + 8) >> 4) << 16 | ((g + 8) >> 4) << 8 | ((b + 8) >> 4);
                elevation[i] = (short)Math.max(0, (y + 8) >> 4);
            }
        }
        return new RingTerrainPreview(snapshot.worldHash(), width, height, rgb, elevation, false);
    }

    /**
     * Reconstruct only the temporary display grid. Colours and heights share
     * the same footprint, centred on each preview sample. Smooth across X
     * zero, but never mix opposite Z rims. Keep the existing size limits.
     */
    RingTerrainPreview forDisplay() {
        int sx = Math.min(8, MAX_COLUMNS / columns);
        int sz = Math.min(4, MAX_ROWS / rows);
        if (sx == 1 && sz == 1) return this;
        int w = sx * columns, h = sz * rows;
        int[] rgb = new int[w * h];
        short[] y = new short[w * h];
        for (int z = 0; z < h; z++) {
            double v = (z + 0.5) / sz - 0.5;
            int row = (int)Math.floor(v);
            int north = Math.max(row, 0) * columns;
            int south = Math.min(row + 1, rows - 1) * columns;
            double fz = weight(v - row);
            for (int x = 0; x < w; x++) {
                double u = (x + 0.5) / sx - 0.5;
                int col = (int)Math.floor(u);
                int left = col < 0 ? columns - 1 : col;
                int right = col + 1 == columns ? 0 : col + 1;
                double fx = weight(u - col);
                int a = north + left, b = north + right, c = south + left, d = south + right;
                int i = z * w + x;
                rgb[i] = channel(a, b, c, d, fx, fz, 16) << 16
                        | channel(a, b, c, d, fx, fz, 8) << 8
                        | channel(a, b, c, d, fx, fz, 0);
                y[i] = (short)interpolate(heights[a] & 65535, heights[b] & 65535,
                        heights[c] & 65535, heights[d] & 65535, fx, fz);
            }
        }
        return new RingTerrainPreview(worldHash, w, h, rgb, y, false);
    }

    private int channel(int a, int b, int c, int d, double fx, double fz, int shift) {
        return interpolate(colors[a] >>> shift & 255, colors[b] >>> shift & 255,
                colors[c] >>> shift & 255, colors[d] >>> shift & 255, fx, fz);
    }

    private static double weight(double fraction) {
        return fraction * fraction * (3.0 - 2.0 * fraction);
    }

    private static int interpolate(int a, int b, int c, int d, double fx, double fz) {
        double north = a + fx * (b - a);
        double south = c + fx * (d - c);
        return (int)(north + fz * (south - north) + 0.5);
    }

    public long worldHash() { return worldHash; }
    public int columns() { return columns; }
    public int rows() { return rows; }
    public int cellCount() { return colors.length; }

    public int color(int column, int row) {
        return colors[index(column, row)] & 0xFFFFFF;
    }

    public float height(int column, int row) {
        return Short.toUnsignedInt(heights[index(column, row)]);
    }

    public int sampleColor(int targetColumn, int targetRow, int targetColumns, int targetRows) {
        return color(sampleIndex(targetColumn, targetColumns, columns),
                sampleIndex(targetRow, targetRows, rows));
    }

    public float sampleHeight(int targetColumn, int targetRow, int targetColumns, int targetRows) {
        return height(sampleIndex(targetColumn, targetColumns, columns),
                sampleIndex(targetRow, targetRows, rows));
    }

    /**
     * Maps a left-to-right display column to canonical preview data with the
     * X=C-1 / X=0 join in the centre of the image instead of at its edges.
     */
    public int centeredSeamSourceColumn(int displayColumn) {
        if (displayColumn < 0 || displayColumn >= columns) {
            throw new IndexOutOfBoundsException("terrain-preview display column outside bounds");
        }
        return Math.floorMod(displayColumn + columns / 2, columns);
    }

    public byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            output.writeByte(FORMAT_VERSION);
            output.writeLong(worldHash);
            output.writeShort(columns);
            output.writeShort(rows);
            // One call to zlib per row. Keep the v1 big-endian height and RGB.
            ByteBuffer row = ByteBuffer.allocate(columns * CELL_BYTES);
            for (int start = 0; start < colors.length; start += columns) {
                row.clear();
                for (int i = start; i < start + columns; i++) {
                    int rgb = colors[i];
                    row.putShort(heights[i]).put((byte)(rgb >>> 16)).putShort((short)rgb);
                }
                output.write(row.array());
            }
        }
        byte[] encoded = bytes.toByteArray();
        if (encoded.length > MAX_COMPRESSED_BYTES) {
            throw new IOException("terrain preview exceeds compressed payload limit");
        }
        return encoded;
    }

    public static RingTerrainPreview decode(byte[] encoded) throws IOException {
        if (encoded.length == 0 || encoded.length > MAX_COMPRESSED_BYTES) {
            throw new IOException("invalid terrain-preview payload size");
        }
        Inflater inflater = new Inflater();
        try (DataInputStream input = new DataInputStream(
                     new InflaterInputStream(new ByteArrayInputStream(encoded), inflater, 8192))) {
            int version = input.readUnsignedByte();
            if (version != FORMAT_VERSION) {
                throw new IOException("unsupported terrain-preview format " + version);
            }
            long worldHash = input.readLong();
            int columns = input.readUnsignedShort();
            int rows = input.readUnsignedShort();
            if (columns <= 0 || rows <= 0 || columns > MAX_COLUMNS || rows > MAX_ROWS) {
                throw new IOException("invalid terrain-preview dimensions");
            }
            int cells = Math.multiplyExact(columns, rows);
            int[] colors = new int[cells];
            short[] heights = new short[cells];
            ByteBuffer row = ByteBuffer.allocate(columns * CELL_BYTES);
            for (int start = 0; start < cells; start += columns) {
                input.readFully(row.array());
                row.clear();
                for (int i = start; i < start + columns; i++) {
                    heights[i] = row.getShort();
                    colors[i] = (row.get() & 255) << 16 | (row.getShort() & 65535);
                }
            }
            if (input.read() != -1 || !inflater.finished() || inflater.getBytesRead() != encoded.length) {
                throw new IOException("trailing or incomplete terrain-preview data");
            }
            return new RingTerrainPreview(worldHash, columns, rows, colors, heights, false);
        } catch (IllegalArgumentException | ArithmeticException exception) {
            throw new IOException("malformed terrain-preview payload", exception);
        } finally {
            inflater.end();
        }
    }

    private int index(int column, int row) {
        if (column < 0 || column >= columns || row < 0 || row >= rows) {
            throw new IndexOutOfBoundsException("terrain-preview cell outside bounds");
        }
        return row * columns + column;
    }

    private static int sampleIndex(int targetIndex, int targetSize, int sourceSize) {
        if (targetIndex < 0 || targetIndex >= targetSize || targetSize <= 0) {
            throw new IndexOutOfBoundsException("terrain-preview sample outside bounds");
        }
        return Math.min(sourceSize - 1,
                (int)(((long)targetIndex * 2L + 1L) * sourceSize / (targetSize * 2L)));
    }
}
