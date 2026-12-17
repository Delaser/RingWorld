package dev.ringworld.world;

import java.util.Objects;
import java.util.Optional;

/**
 * Deterministic traversal of canonical atlas chunks. The default order is X-major.
 *
 * <p>Present chunks are the durable resume journal: resume starts at the first gap
 * or its enclosing band, then skips chunks completed while a job is
 * paused or while ordinary play captures terrain. No separate cursor file or
 * power-of-two X arithmetic is needed.</p>
 */
public final class RingAtlasPregenerationCursor {
    private static final int BAND_COLUMNS = 4;
    private final boolean nearby;
    private final RingGeometry geometry;
    private final RingTerrainAtlas atlas;
    private final int chunksAcross;
    private final long totalChunks;
    private long nextIndex;

    public RingAtlasPregenerationCursor(RingGeometry geometry, RingTerrainAtlas atlas) {
        this(geometry, atlas, false);
    }

    /** Keep consecutive requests near the chunks that are already loaded. */
    public static RingAtlasPregenerationCursor nearby(RingTerrainAtlas atlas) {
        return new RingAtlasPregenerationCursor(atlas.geometry(), atlas, true);
    }

    private RingAtlasPregenerationCursor(RingGeometry geometry, RingTerrainAtlas atlas, boolean nearby) {
        this.nearby = nearby;
        this.geometry = Objects.requireNonNull(geometry, "geometry");
        this.atlas = Objects.requireNonNull(atlas, "atlas");
        if (!geometry.equals(atlas.geometry())) {
            throw new IllegalArgumentException("atlas geometry must match cursor geometry");
        }
        this.chunksAcross = geometry.widthChunks();
        this.totalChunks = checkedTotalChunks(geometry.circumferenceChunks(), chunksAcross);
        this.nextIndex = atlas.firstMissingChunkIndex();
        if (nextIndex < 0 || nextIndex > totalChunks) {
            throw new IllegalStateException("atlas supplied an invalid first missing chunk index");
        }
        // The journal uses canonical X-major indices. Earlier whole bands are
        // complete. Within this band the first gap can be visited in either direction.
        if (nearby && nextIndex < totalChunks) nextIndex -= nextIndex % ((long) chunksAcross * BAND_COLUMNS);
    }

    public long totalChunks() {
        return totalChunks;
    }

    /** The next traversal ordinal, including chunks that may now be skipped. */
    public long nextIndex() {
        return nextIndex;
    }

    /** Returns the next incomplete canonical chunk, or empty after the complete atlas. */
    public Optional<Chunk> nextChunk() {
        while (nextIndex < totalChunks) {
            long visit = nextIndex++;
            Chunk chunk = coordinateAt(nearby ? nearbyIndex(visit) : visit);
            if (!atlas.isChunkPresent(chunk.chunkX(), chunk.chunkRow())) {
                return Optional.of(chunk);
            }
        }
        return Optional.empty();
    }

    // Zigzag along rows in alternating bands. At most four X columns are active
    // in the ordering, including a final short band at odd circumferences.
    private long nearbyIndex(long visit) {
        long band = visit / ((long) chunksAcross * BAND_COLUMNS);
        long first = band * BAND_COLUMNS;
        int span = (int) Math.min(BAND_COLUMNS, geometry.circumferenceChunks() - first);
        long within = visit - first * chunksAcross;
        int row = (int) (within / span);
        int column = (int) (within % span);
        if ((row & 1) != 0) column = span - 1 - column;
        if ((band & 1) != 0) row = chunksAcross - 1 - row;
        return (first + column) * chunksAcross + row;
    }

    /** Derives a deterministic canonical X and finite Z coordinate from an index. */
    public Chunk coordinateAt(long index) {
        if (index < 0 || index >= totalChunks) {
            throw new IndexOutOfBoundsException("chunk index outside canonical traversal: " + index);
        }
        int chunkX = Math.toIntExact(index / chunksAcross);
        int chunkRow = Math.toIntExact(index % chunksAcross);
        int chunkZ = Math.addExact(geometry.minChunkZ(), chunkRow);
        return new Chunk(index, chunkX, chunkRow, chunkZ);
    }

    /** Checked multiplication is intentionally exposed for dimension-limit validation tests. */
    public static long checkedTotalChunks(long circumferenceChunks, long widthChunks) {
        if (circumferenceChunks <= 0 || widthChunks <= 0) {
            throw new IllegalArgumentException("chunk dimensions must be positive");
        }
        return Math.multiplyExact(circumferenceChunks, widthChunks);
    }

    /** Indices are always canonical X-major identities, regardless of traversal order. */
    public record Chunk(long index, int chunkX, int chunkRow, int chunkZ) { }
}
