package dev.ringworld.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Complete 16 by 16 tiles only. Transpose the existing v4 cell records so heights,
 * colours, light and packed layer bytes compress independently. No quantization. */
public final class RingAtlasBatch {
    public static final int CAPACITY = 64;
    private static final int SIDE = RingTerrainAtlas.TILE_SIZE;
    private static final int CELLS = SIDE * SIDE;
    private static final int STRIDE = RingTerrainAtlas.ESTIMATED_BYTES_PER_CELL;
    private static final int TILE = CELLS * STRIDE;
    private static final int MAX_RAW = (Integer.BYTES + TILE) * CAPACITY;
    public static final int MAX_BYTES = MAX_RAW + 256;

    private RingAtlasBatch() {}

    public static boolean supported(RingTerrainAtlas atlas) {
        return atlas.columns() % SIDE == 0 && atlas.rows() % SIDE == 0;
    }

    // Two compressor threads and one client owner. Reuse only scratch, never
    // the bytes handed to the network. A short batch writes a complete prefix.
    private static final ThreadLocal<Encoder> ENCODER = ThreadLocal.withInitial(Encoder::new);
    private static final ThreadLocal<byte[]> DECODER = ThreadLocal.withInitial(() -> new byte[MAX_RAW + 1]);

    private static final class Encoder {
        final ByteBuffer tile = ByteBuffer.allocate(TILE);
        final byte[] flat = new byte[MAX_RAW];
        final byte[] output = new byte[MAX_BYTES];
    }

    /** The owner captures only the selected tiles. No live Atlas reaches the compressor. */
    public static final class Writer {
        private final int[] index = new int[CAPACITY];
        private final RingTerrainAtlas.TileRows rows = new RingTerrainAtlas.TileRows(CAPACITY);
        private int size;

        public void add(RingTerrainAtlas source, int x, int z) {
            if (size >= CAPACITY || !supported(source)) throw new IllegalArgumentException("Invalid bulk tile");
            index[size] = z * source.tileColumns() + x;
            rows.capture(size, source, x, z);
            size++;
        }

        public int size() { return size; }

        public byte[] compress() {
            if (size == 0) throw new IllegalStateException("Empty batch");
            int header = size * Integer.BYTES;
            int samples = size * CELLS;
            Encoder encoder = ENCODER.get();
            byte[] flat = encoder.flat;
            ByteBuffer.wrap(flat).asIntBuffer().put(index, 0, size);
            for (int t = 0; t < size; t++) {
                rows.encode(t, encoder.tile.clear());
                byte[] tile = encoder.tile.array();
                for (int k = 0; k < STRIDE; k++) {
                    int dst = header + k * samples + t * CELLS;
                    for (int j = 0; j < CELLS; j++) flat[dst + j] = tile[j * STRIDE + k];
                }
            }
            Deflater zip = new Deflater(Deflater.BEST_SPEED);
            try {
                zip.setInput(flat, 0, header + samples * STRIDE);
                zip.finish();
                byte[] output = encoder.output;
                int n = zip.deflate(output);
                if (!zip.finished()) throw new IllegalStateException("Atlas batch too large");
                return java.util.Arrays.copyOf(output, n);
            } finally { zip.end(); }
        }
    }

    /** Validate every index, the full stream and all flags before the first write. */
    public static boolean apply(RingTerrainAtlas target, byte[] payload) throws IOException {
        if (!supported(target) || payload.length > MAX_BYTES) throw new IOException("Invalid Atlas batch");
        Inflater zip = new Inflater();
        byte[] flat = DECODER.get();
        int n;
        try {
            zip.setInput(payload);
            n = zip.inflate(flat);
            if (!zip.finished() || zip.getRemaining() != 0 || n == 0 || n % (Integer.BYTES + TILE) != 0) {
                throw new IOException("Invalid Atlas batch length");
            }
        } catch (DataFormatException ex) {
            throw new IOException("Invalid Atlas batch compression", ex);
        } finally { zip.end(); }
        int count = n / (Integer.BYTES + TILE);
        int columns = target.tileColumns();
        int[] index = new int[count];
        ByteBuffer.wrap(flat).asIntBuffer().get(index);
        for (int i = 0; i < count; i++) {
            if (index[i] < 0 || index[i] >= columns * target.tileRows()) throw new IOException("Invalid tile");
            for (int j = 0; j < i; j++) if (index[j] == index[i]) throw new IOException("Duplicate tile");
        }
        int header = count * Integer.BYTES;
        int samples = count * CELLS;
        for (int j = 0; j < samples; j++) {
            if (flat[header + j] != 1) throw new IOException("Incomplete dense tile");
        }
        boolean changed = false;
        byte[] tile = new byte[TILE + 2];
        tile[0] = tile[1] = SIDE;
        for (int t = 0; t < count; t++) {
            for (int k = 0; k < STRIDE; k++) {
                int src = header + k * samples + t * CELLS;
                for (int j = 0; j < CELLS; j++) tile[2 + j * STRIDE + k] = flat[src + j];
            }
            changed |= target.applyTile(index[t] % columns, index[t] / columns, tile);
        }
        return changed;
    }
}
