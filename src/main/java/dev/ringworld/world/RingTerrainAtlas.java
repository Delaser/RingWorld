package dev.ringworld.world;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * A compact, canonical overview of the generated ring surface. X is periodic,
 * Z spans the finite band, and each cell stores the real surface height,
 * map colour, and exposed block-light level sampled from a generated chunk.
 *
 * <p>The atlas deliberately contains data rather than a GPU texture. That
 * keeps the file/network format independent from Minecraft's renderer and
 * lets the sky mesh bilinearly sample exactly the same tiled cache.</p>
 */
public final class RingTerrainAtlas {
    /** Format 10 adds water coverage in the upper nibble of the existing light byte. */
    // Sampling semantics changed: cached top-only columns must be rebuilt.
    public static final int FORMAT_VERSION = 11;
    public static final int SAMPLE_STEP_BLOCKS = 1;
    public static final int TILE_SIZE = 16;
    /** A recent cache can be privately repaired in at most eight normal tile batches. */
    public static final int MAX_REPAIR_TILES = 64;
    public static final int MAX_REPAIR_REVISIONS = 32;
    /** Short height, top and side colours, packed light/water byte, and presence accounting per cell. */
    public static final int ESTIMATED_BYTES_PER_CELL = 12;
    private static final int MAGIC = 0x52574154; // RWAT
    // Both the v4 tile and format-11 disk record are fixed-width, big-endian.
    private static final int RECORD_BYTES = 1 + Short.BYTES + Integer.BYTES + 1 + Integer.BYTES;

    private final RingGeometry geometry;
    private final long worldHash;
    private final int sampleStep;
    private final int columns;
    private final int rows;
    // Snapshots share pages. Each owner detaches only the pages it subsequently edits.
    private static final int PAGE_SHIFT = 10;
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    private static final int PAGE_MASK = PAGE_SIZE - 1;
    private static final Page EMPTY = new Page();
    private final Page[] pages;
    private final java.util.BitSet writable = new java.util.BitSet();
    private final int cellCount;

    private static final class Page {
        final short[] heights;
        final int[] colors;
        final int[] sideColors;
        final byte[] blockLights;
        final boolean[] present;

        Page() {
            heights = new short[PAGE_SIZE];
            colors = new int[PAGE_SIZE];
            sideColors = new int[PAGE_SIZE];
            blockLights = new byte[PAGE_SIZE];
            present = new boolean[PAGE_SIZE];
        }

        Page(Page source) {
            heights = source.heights.clone();
            colors = source.colors.clone();
            sideColors = source.sideColors.clone();
            blockLights = source.blockLights.clone();
            present = source.present.clone();
        }
    }

    private Page writablePage(int index) {
        int page = index >>> PAGE_SHIFT;
        if (!writable.get(page)) {
            pages[page] = pages[page] == EMPTY ? new Page() : new Page(pages[page]);
            writable.set(page);
        }
        return pages[page];
    }

    // X-major indexing matches the pregeneration cursor. Partial edge chunks can own fewer samples.
    private final short[] missingByChunk;
    private final short[] samplesByTile;
    private final java.util.BitSet populatedTiles = new java.util.BitSet();
    // Same per-cell contributions as the complete fingerprint. Only 16 KiB
    // for a one-block Large ring. A reconnect never walks the server grid.
    private final long[] resumeFingerprints;
    private long contentFingerprint;
    private int completeChunks;
    private int presentCount;
    private long revision;

    public RingTerrainAtlas(RingGeometry geometry, long worldHash) {
        this(geometry, worldHash, SAMPLE_STEP_BLOCKS);
    }

    public RingTerrainAtlas(RingGeometry geometry, long worldHash, int sampleStep) {
        if (sampleStep <= 0 || 16 % sampleStep != 0) {
            throw new IllegalArgumentException("atlas sample step must divide one chunk");
        }
        this.geometry = geometry;
        this.worldHash = worldHash;
        this.sampleStep = sampleStep;
        this.columns = divideCeil(geometry.circumferenceBlocks(), sampleStep);
        this.rows = divideCeil(geometry.widthBlocks(), sampleStep);
        long cells = Math.multiplyExact((long)columns, rows);
        if (cells > RingDimensionReport.MAX_ATLAS_CELLS) {
            throw new IllegalArgumentException(RingDimensionReport.atlasLimitMessage(cells));
        }
        this.cellCount = Math.toIntExact(cells);
        missingByChunk = new short[Math.multiplyExact(geometry.circumferenceChunks(), geometry.widthChunks())];
        samplesByTile = new short[Math.multiplyExact(tileColumns(), tileRows())];
        resumeFingerprints = new long[divideCeil(samplesByTile.length, RingAtlasResume.TILES)];
        resetCoverage();
        pages = new Page[divideCeil(cellCount, PAGE_SIZE)];
        Arrays.fill(pages, EMPTY);
    }

    /** Validate a received grid before allocating pages or coverage counters. */
    public static boolean matchesGrid(RingGeometry geometry, int step, int columns, int rows) {
        return step > 0 && 16 % step == 0
                && columns == divideCeil(geometry.circumferenceBlocks(), step)
                && rows == divideCeil(geometry.widthBlocks(), step)
                && (long)columns * rows <= RingDimensionReport.MAX_ATLAS_CELLS;
    }

    public static long worldHash(RingWorldSettings settings) {
        long value = RingLayoutFingerprint.compute(settings);
        value = RingLayoutFingerprint.mix(value ^ ((long)FORMAT_VERSION << 32));
        return RingLayoutFingerprint.mix(value
                ^ SAMPLE_STEP_BLOCKS);
    }

    public RingGeometry geometry() { return geometry; }
    public long worldHash() { return worldHash; }
    public int sampleStep() { return sampleStep; }

    // A Medium cell uses the block at offset (1, 1), centred 1.5 blocks from the cell edge.
    double sampleCenterInCells() {
        return sampleStep == RingLodQuality.MEDIUM.sampleStep() ? 0.75 : 0.5;
    }

    double sampleCoordinate(double blockOffset) {
        return blockOffset / sampleStep - sampleCenterInCells();
    }

    public int columns() { return columns; }
    public int rows() { return rows; }
    public int tileColumns() { return divideCeil(columns, TILE_SIZE); }
    public int tileRows() { return divideCeil(rows, TILE_SIZE); }
    public int presentCount() { return presentCount; }
    public long revision() { return revision; }
    public java.util.BitSet populatedTiles() { return (java.util.BitSet)populatedTiles.clone(); }
    public long contentFingerprint() { return contentFingerprint; }

    int tileSamples(int tile) { return samplesByTile[tile]; }
    long resumeFingerprint(int group) { return resumeFingerprints[group]; }

    boolean resumeTilesMatchChunks() {
        return sampleStep == 1 && geometry.minWidthZ() % TILE_SIZE == 0;
    }

    /** Complete tiles in a private resume candidate. When each tile is one chunk
     * the presence counters can move once per tile and the fingerprint once per
     * group. Keep page ownership intact even for a group split across rows. */
    void discardResumeGroup(int group) {
        if (!resumeTilesMatchChunks()) throw new IllegalStateException("Split Atlas tiles");
        int first = group * RingAtlasResume.TILES;
        int limit = Math.min(samplesByTile.length, first + RingAtlasResume.TILES);
        int across = tileColumns();
        for (int tile = first; tile < limit;) {
            int x = tile % across;
            int y = tile / across * TILE_SIZE;
            int span = Math.min(limit - tile, across - x);
            for (int t = x; t < x + span; t++) {
                changePresence(t * TILE_SIZE, y, -TILE_SIZE * TILE_SIZE);
            }
            for (int row = y; row < y + TILE_SIZE; row++) {
                int start = index(x * TILE_SIZE, row);
                int end = start + span * TILE_SIZE;
                while (start < end) {
                    int offset = start & PAGE_MASK;
                    int count = Math.min(PAGE_SIZE - offset, end - start);
                    Arrays.fill(writablePage(start).present, offset, offset + count, false);
                    start += count;
                }
            }
            tile += span;
        }
        contentFingerprint ^= resumeFingerprints[group];
        resumeFingerprints[group] = 0L;
    }

    private void updateFingerprint(int column, int row, long delta) {
        contentFingerprint ^= delta;
        int tile = (row / TILE_SIZE) * tileColumns() + column / TILE_SIZE;
        resumeFingerprints[tile / RingAtlasResume.TILES] ^= delta;
    }

    // Include position and every field that goes over the wire. XOR lets an edit replace just its own contribution.
    private static long sampleFingerprint(int index, Page page, int offset) {
        if (!page.present[offset]) return 0;
        long value = RingLayoutFingerprint.mix(index + 0x9E3779B97F4A7C15L);
        value = RingLayoutFingerprint.mix(value ^ (Short.toUnsignedLong(page.heights[offset]) << 48)
                ^ Integer.toUnsignedLong(page.colors[offset]));
        return RingLayoutFingerprint.mix(value ^ ((long)Byte.toUnsignedInt(page.blockLights[offset]) << 32)
                ^ Integer.toUnsignedLong(page.sideColors[offset]));
    }

    void copyCacheImageTo(RingAtlasCacheImage destination) {
        if (!destination.matches(this)) throw new IllegalArgumentException("cache image layout differs");
        for (int first = 0; first < cellCount; first += PAGE_SIZE) {
            Page page = pages[first >>> PAGE_SHIFT];
            destination.capturePage(first, Math.min(PAGE_SIZE, cellCount - first), page.heights,
                    page.colors, page.sideColors, page.blockLights, page.present, revision);
        }
    }

    public int cellCount() { return cellCount; }
    public long estimatedMemoryBytes() {
        return (long)cellCount * ESTIMATED_BYTES_PER_CELL;
    }
    public long estimatedWireBytes() {
        return (long)cellCount * ESTIMATED_BYTES_PER_CELL
                + (long)tileColumns() * tileRows() * 2L;
    }
    public boolean isComplete() { return presentCount == cellCount; }
    public double completion() { return cellCount == 0 ? 1.0 : (double)presentCount / cellCount; }

    /** Stable key for mesh height and distinct side-material vertex colours. */
    public long surfaceHeightFingerprint() {
        return surfaceHeightFingerprint(RingWallStyle.DEFAULT.thicknessBlocks());
    }

    public long surfaceHeightFingerprint(int rimThickness) {
        return surfaceHeightFingerprint(rimThickness, null, null);
    }

    /** Serial texture worker only. Retain the same immutable pages as the display
     * snapshot, never a cache on a shared page or a reference to a live world. */
    static final class SurfaceKeys {
        private RingTerrainAtlas prior;
        private long[] keys;
        private int rim;

        long resolve(RingTerrainAtlas atlas, int rimThickness) {
            RingTerrainAtlas before = prior;
            if (before == null || rim != rimThickness || before.sampleStep != atlas.sampleStep
                    || before.worldHash != atlas.worldHash || !before.geometry.equals(atlas.geometry)) {
                before = null;
                keys = new long[atlas.pages.length];
            }
            // An interrupted calculation must never pair partially updated keys
            // with an earlier snapshot. Detach on any subsequent edit, too.
            prior = null;
            long result = atlas.surfaceHeightFingerprint(rimThickness, before, keys);
            prior = atlas.snapshot();
            rim = rimThickness;
            return result;
        }
    }

    private long surfaceHeightFingerprint(int rimThickness, RingTerrainAtlas before, long[] keys) {
        // The rim closure bakes the highest of the two neighbouring rows' side colours even when it equals the top.
        double innerWidth = geometry.widthBlocks() - 2.0 * rimThickness;
        double inset = rimThickness + Math.min(sampleStep, innerWidth);
        int lowRow = (int)Math.floor(sampleCoordinate(inset));
        int highRow = (int)Math.floor(sampleCoordinate(geometry.widthBlocks() - inset));
        long fingerprint = 0xCBF29CE484222325L;
        boolean medium = sampleStep == RingLodQuality.MEDIUM.sampleStep();
        for (int p = 0; p < pages.length; p++) {
            Page page = pages[p];
            long key;
            if (before != null && page == before.pages[p]) {
                key = keys[p];
            } else {
                int first = p << PAGE_SHIFT;
                int length = Math.min(PAGE_SIZE, cellCount - first);
                key = 0xCBF29CE484222325L;
                for (int i = 0; i < length;) {
                    int row = (first + i) / columns;
                    int end = Math.min(length, (row + 1) * columns - first);
                    boolean rim = rimThickness > 0
                            && (row == lowRow || row == lowRow + 1 || row == highRow || row == highRow + 1);
                    for (; i < end; i++) {
                        key ^= surfaceSample(page, i, medium, rim);
                        key *= 0x100000001B3L;
                    }
                }
                if (keys != null) keys[p] = key;
            }
            fingerprint ^= RingLayoutFingerprint.mix(key);
            fingerprint *= 0x100000001B3L;
        }
        fingerprint ^= Integer.toUnsignedLong(columns);
        fingerprint *= 0x100000001B3L;
        return fingerprint ^ Integer.toUnsignedLong(rows);
    }

    private static long surfaceSample(Page page, int i, boolean medium, boolean rim) {
        if (!page.present[i]) return 0L;
        int side = page.sideColors[i], top = page.colors[i];
        boolean distinct = ((side ^ top) & 0xffffff) != 0;
        long sample = 0x1_0000L | Short.toUnsignedLong(page.heights[i]);
        if (rim || distinct) {
            sample |= ((distinct ? 0x1000000L : 0x2000000L) | (side & 0xffffff)) << 17;
        }
        if ((page.blockLights[i] & 0xf0) == 0xf0) sample |= 1L << 49;
        if (medium && shoreline(page, i)) sample |= 1L << 48;
        // Set flags before mixing the layer. Its hash can already have bit 48
        // set, which would otherwise mask a dry-to-shoreline change.
        int span = layer(top, side);
        if (span != 0) sample ^= RingLayoutFingerprint.mix((long)span << 24 | (top & 0xffffff));
        return RingLayoutFingerprint.mix(sample);
    }

    /**
     * Returns an independent point-in-time copy suitable for loader-neutral
     * background work. Network updates and server recaptures may continue to
     * mutate the live atlas without racing consumers of this snapshot.
     */
    public RingTerrainAtlas snapshot() {
        return new RingTerrainAtlas(this);
    }

    // Clone the current coverage directly. Building an empty grid first would
    // fill every chunk, tile and page slot just to overwrite those arrays.
    private RingTerrainAtlas(RingTerrainAtlas source) {
        geometry = source.geometry;
        worldHash = source.worldHash;
        sampleStep = source.sampleStep;
        columns = source.columns;
        rows = source.rows;
        cellCount = source.cellCount;
        pages = source.pages.clone();
        missingByChunk = source.missingByChunk.clone();
        samplesByTile = source.samplesByTile.clone();
        resumeFingerprints = source.resumeFingerprints.clone();
        populatedTiles.or(source.populatedTiles);
        contentFingerprint = source.contentFingerprint;
        completeChunks = source.completeChunks;
        presentCount = source.presentCount;
        revision = source.revision;
        source.writable.clear();
    }

    /** Replaces an exclusively owned workspace snapshot. Either owner detaches on its next edit. */
    public void copySnapshotTo(RingTerrainAtlas copy) {
        if (copy == this || !geometry.equals(copy.geometry) || worldHash != copy.worldHash
                || sampleStep != copy.sampleStep) throw new IllegalArgumentException("snapshot layout differs");
        copy.writable.clear();
        copy.populatedTiles.clear();
        System.arraycopy(pages, 0, copy.pages, 0, pages.length);
        writable.clear();
        System.arraycopy(missingByChunk, 0, copy.missingByChunk, 0, missingByChunk.length);
        System.arraycopy(samplesByTile, 0, copy.samplesByTile, 0, samplesByTile.length);
        copy.populatedTiles.or(populatedTiles);
        System.arraycopy(resumeFingerprints, 0, copy.resumeFingerprints, 0, resumeFingerprints.length);
        copy.contentFingerprint = contentFingerprint;
        copy.completeChunks = completeChunks;
        copy.presentCount = presentCount;
        copy.revision = revision;
    }


    /** Owner-thread local join. Only a complete, exact cache hit can replace a tile download. */
    public Optional<RingTerrainAtlas> snapshotIfMatching(RingGeometry expected, long hash,
            long expectedRevision, int step, long fingerprint) {
        if (!isComplete() || worldHash != hash || !geometry.equals(expected) || sampleStep != step
                || revision != expectedRevision || contentFingerprint != fingerprint) return Optional.empty();
        return Optional.of(snapshot());
    }

    /**
     * Compare two immutable worker inputs. Shared pages cannot have
     * changed. Detached pages may include unchanged cells, including edits that
     * were reverted between builds. A null result requests a full rebuild.
     */
    BitSet changesSince(RingTerrainAtlas before, int limit) {
        if (before == null || worldHash != before.worldHash || sampleStep != before.sampleStep
                || !geometry.equals(before.geometry) || isComplete() != before.isComplete()) return null;
        var changed = new BitSet();
        for (int p = 0; p < pages.length; p++) {
            Page current = pages[p], previous = before.pages[p];
            if (current == previous) continue;
            int first = p << PAGE_SHIFT;
            int length = Math.min(PAGE_SIZE, cellCount - first);
            for (int i = 0; i < length; i++) {
                if (current.present[i] != previous.present[i] || current.heights[i] != previous.heights[i]
                        || current.colors[i] != previous.colors[i]
                        || current.sideColors[i] != previous.sideColors[i] || current.blockLights[i] != previous.blockLights[i]) {
                    if (--limit < 0) return null;
                    changed.set(first + i);
                }
            }
        }
        return changed;
    }

    /** Compare just the column range sampled by one detail strip, including its
     * western neighbour. Shared rows are cheap even when a different strip was
     * edited. Use the actual samples rather than the delayed texture revision. */
    public boolean sameVoxelStrip(RingTerrainAtlas before, int start) {
        if (before == null || worldHash != before.worldHash || sampleStep != 1 || before.sampleStep != 1
                || !isComplete() || !before.isComplete() || !geometry.equals(before.geometry)
                || start < 0 || start > columns - RingVoxelStrip.WIDTH) return false;
        if (this == before) return true;
        for (int z = 0; z < rows; z++) {
            int from = z * columns + start;
            if (start == 0) {
                if (!sameRange(before, from + columns - 1, 1)) return false;
            } else from--;
            if (!sameRange(before, from, RingVoxelStrip.WIDTH + (start == 0 ? 0 : 1))) return false;
        }
        return true;
    }

    private boolean sameRange(RingTerrainAtlas before, int index, int count) {
        while (count > 0) {
            Page p = pages[index >>> PAGE_SHIFT], q = before.pages[index >>> PAGE_SHIFT];
            int a = index & PAGE_MASK;
            int n = Math.min(count, PAGE_SIZE - a);
            if (p != q) {
                int b = a + n;
                if (!Arrays.equals(p.heights, a, b, q.heights, a, b)
                        || !Arrays.equals(p.colors, a, b, q.colors, a, b)
                        || !Arrays.equals(p.sideColors, a, b, q.sideColors, a, b)) return false;
                // Light is sampled from the regular texture. Only wetness changes these faces.
                for (int j = a; j < b; j++) if ((p.blockLights[j] ^ q.blockLights[j]) < 0) return false;
            }
            index += n;
            count -= n;
        }
        return true;
    }

    /** Owner-thread checkpoint slice; destination is exclusively owned until copying finishes. */
    public void copyCheckpointCells(RingTerrainAtlas destination, int first, int count) {
        if (!geometry.equals(destination.geometry) || worldHash != destination.worldHash
                || sampleStep != destination.sampleStep || first < 0 || count < 0
                || first > cellCount - count) throw new IllegalArgumentException("invalid checkpoint slice");
        for (int i = first; i < first + count;) {
            int offset = i & PAGE_MASK;
            int length = Math.min(first + count - i, PAGE_SIZE - offset);
            Page source = pages[i >>> PAGE_SHIFT];
            if (source != destination.pages[i >>> PAGE_SHIFT]) {
                Page target = destination.writablePage(i);
                // Account for the destination's actual bytes, including repairs of a
                // previously copied slice. Equal cell counts do not prove equal content.
                for (int j = offset; j < offset + length; j++) {
                    int index = i + j - offset;
                    if (source.present[j] != target.present[j]) {
                        destination.changePresence(index % columns, index / columns, source.present[j] ? 1 : -1);
                    } else if (!source.present[j] || (source.heights[j] == target.heights[j]
                            && source.colors[j] == target.colors[j] && source.sideColors[j] == target.sideColors[j]
                            && source.blockLights[j] == target.blockLights[j])) {
                        continue;
                    }
                    destination.updateFingerprint(index % columns, index / columns,
                            sampleFingerprint(index, target, j) ^ sampleFingerprint(index, source, j));
                }
                System.arraycopy(source.heights, offset, target.heights, offset, length);
                System.arraycopy(source.colors, offset, target.colors, offset, length);
                System.arraycopy(source.sideColors, offset, target.sideColors, offset, length);
                System.arraycopy(source.blockLights, offset, target.blockLights, offset, length);
                System.arraycopy(source.present, offset, target.present, offset, length);
            }
            i += length;
        }
    }

    /** Call only after all slices and subsequently dirtied slices match this live source. */
    public void finishCheckpointCopy(RingTerrainAtlas source) {
        if (!geometry.equals(source.geometry) || worldHash != source.worldHash
                || sampleStep != source.sampleStep || presentCount != source.presentCount
                || contentFingerprint != source.contentFingerprint) {
            throw new IllegalStateException("incomplete checkpoint copy");
        }
        revision = source.revision;
    }

    /** Advances one coalesced authoritative surface-change generation. */
    public long advanceRevision() {
        revision = Math.addExact(revision, 1L);
        return revision;
    }

    /** Commits a fully received authoritative revision without allowing rollback. */
    public boolean commitRevision(long incomingRevision) throws IOException {
        if (incomingRevision < 0L) throw new IOException("negative terrain atlas revision");
        if (incomingRevision < revision) return false;
        boolean changed = incomingRevision > revision;
        revision = incomingRevision;
        return changed;
    }

    /** Stores a sample selected by canonical block coordinates. */
    public boolean putBlockSample(int blockX, int blockZ, int surfaceY, int mapColor) {
        return putBlockSample(blockX, blockZ, surfaceY, mapColor, 0);
    }

    public boolean putBlockSample(int blockX, int blockZ, int surfaceY,
                                  int mapColor, int blockLight) {
        return putBlockSample(blockX, blockZ, surfaceY, mapColor, blockLight, mapColor);
    }

    public boolean putBlockSample(int blockX, int blockZ, int surfaceY,
                                  int mapColor, int blockLight, int sideColor) {
        return putBlockSample(blockX, blockZ, surfaceY, mapColor, blockLight, sideColor, 0);
    }

    public boolean putBlockSample(int blockX, int blockZ, int surfaceY,
                                  int mapColor, int blockLight, int sideColor, int waterCoverage) {
        int column = geometry.wrapBlockX(blockX) / sampleStep;
        int row = Math.floorDiv(blockZ - geometry.minWidthZ(), sampleStep);
        if (row < 0 || row >= rows) return false;
        return putCell(column, row, surfaceY, mapColor, blockLight, sideColor, waterCoverage);
    }

    public boolean putCell(int column, int row, int surfaceY, int mapColor) {
        return putCell(column, row, surfaceY, mapColor, 0);
    }

    public boolean putCell(int column, int row, int surfaceY,
                           int mapColor, int blockLight) {
        return putCell(column, row, surfaceY, mapColor, blockLight, mapColor);
    }

    public boolean putCell(int column, int row, int surfaceY,
                           int mapColor, int blockLight, int sideColor) {
        return putCell(column, row, surfaceY, mapColor, blockLight, sideColor, 0);
    }

    public boolean putCell(int column, int row, int surfaceY,
                           int mapColor, int blockLight, int sideColor, int waterCoverage) {
        return putCell(column, row, surfaceY, mapColor, blockLight, sideColor, waterCoverage, 0);
    }

    public boolean putCell(int column, int row, int surfaceY,
                           int mapColor, int blockLight, int sideColor, int waterCoverage, int layer) {
        if (waterCoverage < 0 || waterCoverage > 15) {
            throw new IllegalArgumentException("atlas water coverage must be between 0 and 15");
        }
        if (column < 0 || column >= columns || row < 0 || row >= rows) return false;
        if (blockLight < 0 || blockLight > 15) {
            throw new IllegalArgumentException("atlas block light must be between 0 and 15");
        }
        short clampedHeight = (short)Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, surfaceY));
        // The existing RGB fields have a spare byte each in both the cache and the network tile.
        int rgb = (mapColor & 0xffffff) | (layer >>> 8) << 24;
        int side = (sideColor & 0xffffff) | layer << 24;
        byte light = (byte)(blockLight | waterCoverage << 4);
        return putEncoded(column, row, clampedHeight, rgb, light, side);
    }

    private boolean putEncoded(int column, int row, short clampedHeight, int rgb, byte light, int side) {
        int index = index(column, row);
        Page page = pages[index >>> PAGE_SHIFT];
        boolean changed = !page.present[index & PAGE_MASK] || page.heights[index & PAGE_MASK] != clampedHeight
                || page.colors[index & PAGE_MASK] != rgb || page.blockLights[index & PAGE_MASK] != light
                || page.sideColors[index & PAGE_MASK] != side;
        if (!changed) return false;
        long previous = sampleFingerprint(index, page, index & PAGE_MASK);
        page = writablePage(index);
        if (!page.present[index & PAGE_MASK]) {
            page.present[index & PAGE_MASK] = true;
            changePresence(column, row, 1);
        }
        page.heights[index & PAGE_MASK] = clampedHeight;
        page.colors[index & PAGE_MASK] = rgb;
        page.sideColors[index & PAGE_MASK] = side;
        page.blockLights[index & PAGE_MASK] = light;
        updateFingerprint(column, row, previous ^ sampleFingerprint(index, page, index & PAGE_MASK));
        return true;
    }

    /** Persist unavailable dirty samples as missing so the resume cursor revisits them. */
    public boolean invalidateCell(int column, int row) {
        if (!hasCell(column, row)) return false;
        int index = index(wrapColumn(column), row);
        updateFingerprint(wrapColumn(column), row, sampleFingerprint(index, pages[index >>> PAGE_SHIFT], index & PAGE_MASK));
        writablePage(index).present[index & PAGE_MASK] = false;
        changePresence(wrapColumn(column), row, -1);
        return true;
    }

    public boolean hasCell(int column, int row) {
        if (row < 0 || row >= rows) return false;
        int index = index(wrapColumn(column), row);
        Page page = pages[index >>> PAGE_SHIFT];
        return page.present[index & PAGE_MASK];
    }

    /** One source cell per output texel. Keep the placeholder RGB for a missing cell. */
    int surfaceTexel(int index, int fallback) {
        Page page = pages[index >>> PAGE_SHIFT];
        int offset = index & PAGE_MASK;
        if (!page.present[offset]) return fallback & 0xFFFFFF;
        int packed = page.blockLights[offset] & 255;
        return ((packed & 15) * 17 << 24)
                | RingSurfaceLod.displayColor(page.colors[offset], (packed >>> 4) / 15.0);
    }

    /** Raw canonical texel access for the client-side GPU surface texture. */
    public int cellColor(int column, int row) {
        if (row < 0 || row >= rows) return -1;
        int index = index(wrapColumn(column), row);
        Page page = pages[index >>> PAGE_SHIFT];
        return page.present[index & PAGE_MASK] ? page.colors[index & PAGE_MASK] & 0xffffff : -1;
    }

    public int cellSideColor(int column, int row) {
        if (row < 0 || row >= rows) return -1;
        int index = index(wrapColumn(column), row);
        Page page = pages[index >>> PAGE_SHIFT];
        return page.present[index & PAGE_MASK] ? page.sideColors[index & PAGE_MASK] & 0xffffff : -1;
    }

    private static int layer(int top, int side) {
        return ((top >>> 24) << 8) | (side >>> 24);
    }

    public int cellLayer(int column, int row) {
        if (row < 0 || row >= rows) return 0;
        int i = index(wrapColumn(column), row);
        Page page = pages[i >>> PAGE_SHIFT];
        return page.present[i & PAGE_MASK] ? layer(page.colors[i & PAGE_MASK], page.sideColors[i & PAGE_MASK]) : 0;
    }

    /** One lookup for a complete mesh footprint. Layered or fully wet cells
     * veto the fit. The sentinel is outside the stored short height range. */
    int fitHeight(int column, int row) {
        int i = index(wrapColumn(column), row);
        Page page = pages[i >>> PAGE_SHIFT];
        int offset = i & PAGE_MASK;
        if ((page.blockLights[offset] & 0xf0) == 0xf0
                || layer(page.colors[offset], page.sideColors[offset]) != 0) return Integer.MIN_VALUE;
        return page.heights[offset];
    }

    /** Raw canonical height access for the low-detail cylindrical mesh. */
    public int cellHeight(int column, int row) {
        if (row < 0 || row >= rows) return (int)RingGeometry.SURFACE_Y;
        int index = index(wrapColumn(column), row);
        Page page = pages[index >>> PAGE_SHIFT];
        return page.present[index & PAGE_MASK] ? page.heights[index & PAGE_MASK] : (int)RingGeometry.SURFACE_Y;
    }

    /** A published lighting change preserves every material field and the presence bit. */
    public boolean updateCellLight(int column, int row, int blockLight) {
        if (!hasCell(column, row) || cellBlockLight(column, row) == blockLight) return false;
        return putCell(column, row, cellHeight(column, row), cellColor(column, row), blockLight,
                cellSideColor(column, row), cellWaterCoverage(column, row), cellLayer(column, row));
    }

    /** Raw exposed block-light level, from zero through vanilla's maximum fifteen. */
    public int cellBlockLight(int column, int row) {
        if (row < 0 || row >= rows) return 0;
        int index = index(wrapColumn(column), row);
        Page page = pages[index >>> PAGE_SHIFT];
        return page.present[index & PAGE_MASK] ? page.blockLights[index & PAGE_MASK] & 15 : 0;
    }

    boolean shorelineCell(int column, int row) {
        int index = index(column, row);
        return shoreline(pages[index >>> PAGE_SHIFT], index & PAGE_MASK);
    }

    private static boolean shoreline(Page page, int offset) {
        return (page.blockLights[offset] & 0xf0) != 0
                || (page.colors[offset] & 0xffffff) == net.minecraft.world.level.material.MapColor.SAND.col
                || (page.colors[offset] & 0xffffff) == RingSurfaceLod.VANILLA_SAND_TOP_RGB;
    }

    public int cellWaterCoverage(int column, int row) {
        if (row < 0 || row >= rows) return 0;
        int index = index(wrapColumn(column), row);
        Page page = pages[index >>> PAGE_SHIFT];
        return page.present[index & PAGE_MASK] ? (page.blockLights[index & PAGE_MASK] & 255) >>> 4 : 0;
    }

    /**
     * Bilinearly samples the overview. X wraps at the exact ring seam. Missing
     * neighbours are ignored so a partly generated atlas improves the Arch
     * progressively without producing zero-height spikes.
     */
    public SurfaceSample sample(double canonicalX, double canonicalZ) {
        return sampleWithFactory(canonicalX, canonicalZ, IMMUTABLE_SAMPLE_FACTORY);
    }

    /** Fills caller-owned scratch storage; do not share or retain it as an immutable snapshot. */
    public void sampleInto(double canonicalX, double canonicalZ, MutableSurfaceSample destination) {
        sampleWithFactory(canonicalX, canonicalZ,
                java.util.Objects.requireNonNull(destination, "destination").receiver);
    }

    private <T> T sampleWithFactory(double canonicalX, double canonicalZ, SampleFactory<T> factory) {
        double atlasX = sampleCoordinate(geometry.wrapX(canonicalX));
        double atlasZ = sampleCoordinate(canonicalZ - geometry.minWidthZ());
        int x0 = (int)Math.floor(atlasX);
        int z0 = (int)Math.floor(atlasZ);
        double fx = atlasX - x0;
        double fz = atlasZ - z0;

        double height = 0.0;
        double red = 0.0;
        double green = 0.0;
        double blue = 0.0;
        double blockLight = 0.0;
        double waterCoverage = 0.0;
        double weightTotal = 0.0;
        for (int dz = 0; dz <= 1; dz++) {
            int row = Math.max(0, Math.min(rows - 1, z0 + dz));
            double wz = dz == 0 ? 1.0 - fz : fz;
            for (int dx = 0; dx <= 1; dx++) {
                int column = Math.floorMod(x0 + dx, columns);
                double wx = dx == 0 ? 1.0 - fx : fx;
                double weight = wx * wz;
                int index = index(column, row);
                Page page = pages[index >>> PAGE_SHIFT];
                if (!page.present[index & PAGE_MASK] || weight <= 0.0) continue;
                height += page.heights[index & PAGE_MASK] * weight;
                red += (page.colors[index & PAGE_MASK] >> 16 & 0xFF) * weight;
                green += (page.colors[index & PAGE_MASK] >> 8 & 0xFF) * weight;
                blue += (page.colors[index & PAGE_MASK] & 0xFF) * weight;
                blockLight += (page.blockLights[index & PAGE_MASK] & 15) * weight;
                waterCoverage += ((page.blockLights[index & PAGE_MASK] & 255) >>> 4) / 15.0 * weight;
                weightTotal += weight;
            }
        }
        if (weightTotal <= 0.0) return factory.missing();
        int color = clampColor(red / weightTotal) << 16
                | clampColor(green / weightTotal) << 8
                | clampColor(blue / weightTotal);
        return factory.create(height / weightTotal, color,
                blockLight / weightTotal, weightTotal, waterCoverage / weightTotal);
    }

    private void encodeCell(ByteBuffer output, int index) {
        Page page = pages[index >>> PAGE_SHIFT];
        encodeCell(output, page, index & PAGE_MASK);
    }

    private static void encodeCell(ByteBuffer output, Page page, int i) {
        output.put((byte)(page.present[i] ? 1 : 0));
        output.putShort(page.heights[i]);
        output.putInt(page.colors[i]);
        output.put(page.blockLights[i]);
        output.putInt(page.sideColors[i]);
    }

    /**
     * A dense tile row is aligned to TILE_SIZE and fits in one page. Pin just
     * those rows on the owner thread. A later write detaches the page as for a
     * normal snapshot. Workers receive neither the live Atlas nor its page table.
     */
    static final class TileRows {
        private final Page[] pages;
        private final short[] offsets;

        TileRows(int capacity) {
            pages = new Page[capacity * TILE_SIZE];
            offsets = new short[pages.length];
        }

        void capture(int slot, RingTerrainAtlas atlas, int tileX, int tileZ) {
            atlas.checkTile(tileX, tileZ);
            if (atlas.columns % TILE_SIZE != 0 || atlas.rows % TILE_SIZE != 0) {
                throw new IllegalArgumentException("Expected full Atlas tiles");
            }
            int start = atlas.index(tileX * TILE_SIZE, tileZ * TILE_SIZE);
            for (int z = 0; z < TILE_SIZE; z++, start += atlas.columns) {
                int row = slot * TILE_SIZE + z;
                int page = start >>> PAGE_SHIFT;
                pages[row] = atlas.pages[page];
                offsets[row] = (short)(start & PAGE_MASK);
                atlas.writable.clear(page);
            }
        }

        void encode(int slot, ByteBuffer out) {
            for (int z = 0; z < TILE_SIZE; z++) {
                int row = slot * TILE_SIZE + z;
                Page page = pages[row];
                int offset = offsets[row];
                for (int x = 0; x < TILE_SIZE; x++) encodeCell(out, page, offset + x);
            }
        }
    }

    public byte[] encodeTile(int tileX, int tileZ) {
        checkTile(tileX, tileZ);
        int firstX = tileX * TILE_SIZE;
        int firstZ = tileZ * TILE_SIZE;
        int width = Math.min(TILE_SIZE, columns - firstX);
        int height = Math.min(TILE_SIZE, rows - firstZ);
        var output = ByteBuffer.allocate(2 + width * height * RECORD_BYTES);
        output.put((byte)width).put((byte)height);
        for (int z = 0; z < height; z++) {
            int start = index(firstX, firstZ + z);
            for (int x = 0; x < width; x++) encodeCell(output, start + x);
        }
        return output.array();
    }

    /**
     * Applies a server tile without erasing more-complete cached cells.
     *
     * @return true only when at least one present cell changed
     */
    public boolean applyTile(int tileX, int tileZ, byte[] data) throws IOException {
        checkTile(tileX, tileZ);
        int firstX = tileX * TILE_SIZE;
        int firstZ = tileZ * TILE_SIZE;
        int width = Math.min(TILE_SIZE, columns - firstX);
        int height = Math.min(TILE_SIZE, rows - firstZ);
        // Reject a short or trailing record before publishing any part of
        // the tile. The fixed layout makes this check exact, including rims.
        if (data.length != 2 + width * height * RECORD_BYTES) {
            throw new IOException("terrain atlas tile length does not match metadata");
        }
        var input = ByteBuffer.wrap(data);
        if (input.get() != width || input.get() != height) {
            throw new IOException("terrain atlas tile dimensions do not match metadata");
        }
        // Check the entire tile first, including its last flag, before a
        // single edit can reach the live atlas or a pending cache repair.
        for (int i = 2; i < data.length; i += RECORD_BYTES) {
            if ((data[i] & ~1) != 0) throw new IOException("invalid terrain atlas presence flag");
        }
        boolean changed = false;
        for (int z = 0; z < height; z++) {
            for (int x = 0; x < width; x++) {
                if (input.get() == 0) {
                    input.position(input.position() + RECORD_BYTES - 1);
                    continue;
                }
                changed |= putEncoded(firstX + x, firstZ + z, input.getShort(),
                        input.getInt(), input.get(), input.getInt());
            }
        }
        return changed;
    }

    public void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(Files.newOutputStream(temporary), 32 * 1024)))) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            output.writeLong(worldHash);
            output.writeInt(geometry.widthBlocks());
            output.writeInt(geometry.circumferenceBlocks());
            output.writeInt(sampleStep);
            output.writeInt(columns);
            output.writeInt(rows);
            output.writeLong(revision);
            var block = ByteBuffer.allocate(PAGE_SIZE * RECORD_BYTES);
            for (int start = 0; start < cellCount; start += PAGE_SIZE) {
                block.clear();
                int end = Math.min(start + PAGE_SIZE, cellCount);
                for (int i = start; i < end; i++) encodeCell(block, i);
                output.write(block.array(), 0, block.position());
            }
        }
        try {
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static RingTerrainAtlas load(Path path, RingGeometry expectedGeometry,
                                        long expectedHash) throws IOException {
        return readCache(path, expectedGeometry, expectedHash, -1L, -1L, null).orElseThrow();
    }

    /** Untrusted partial grid. Never use as a complete-cache subscription. */
    public static Optional<RingTerrainAtlas> loadPartial(Path path, RingGeometry geometry, long hash,
                                                         int step) throws IOException {
        return readCache(path, geometry, hash, 0L, 0L, step)
                .filter(candidate -> !candidate.isComplete() && candidate.presentCount() > 0);
    }

    /** A stale client cache is a normal miss. Its body can be skipped entirely. */
    public static Optional<RingTerrainAtlas> loadIfRevisionMatches(Path path, RingGeometry geometry,
                                                                   long hash, long revision) throws IOException {
        if (revision < 0) throw new IllegalArgumentException("negative expected revision");
        return readCache(path, geometry, hash, revision, revision, null);
    }

    /** Equal layout and revision can also describe two independently edited copies of a save. */
    public static Optional<RingTerrainAtlas> loadMatchingCache(Path path, RingGeometry geometry, long hash,
            long revision, int step, long fingerprint) throws IOException {
        if (revision < 0) throw new IllegalArgumentException("negative expected revision");
        return readCache(path, geometry, hash, revision, revision, step)
                .filter(atlas -> atlas.contentFingerprint == fingerprint);
    }

    /**
     * A recent complete file may supply a private starting point for a repair.
     * Only a matching revision AND fingerprint qualifies for immediate use.
     * Skip older bodies before allocation, as for the normal exact reader.
     */
    public static Optional<RingTerrainAtlas> loadJoinCandidate(Path path, RingGeometry geometry, long hash,
            long revision, int step, long fingerprint) throws IOException {
        if (revision < 0) throw new IllegalArgumentException("negative expected revision");
        long earliest = Math.max(0, revision - MAX_REPAIR_REVISIONS);
        return readCache(path, geometry, hash, earliest, revision, step)
                .filter(atlas -> atlas.canSubscribe(revision, fingerprint));
    }

    private boolean canSubscribe(long target, long fingerprint) {
        return isComplete() && (revision == target ? contentFingerprint == fingerprint
                : revision < target && target - revision <= MAX_REPAIR_REVISIONS);
    }

    /**
     * Remote cache reader only, when both peers support verified tile groups.
     * Return a normal complete join candidate or a private, uncommitted partial.
     * A partial must go through the resume offer, never straight to the renderer.
     */
    public static Optional<RingTerrainAtlas> loadDownloadCandidate(Path path, RingGeometry geometry, long hash,
            long revision, int step, long fingerprint) throws IOException {
        if (revision < 0) throw new IllegalArgumentException("negative expected revision");
        if (step != 1 || geometry.minWidthZ() % TILE_SIZE != 0) {
            return loadMatchingCache(path, geometry, hash, revision, step, fingerprint);
        }
        var disk = readCache(path, geometry, hash, 0, Long.MAX_VALUE, step);
        if (disk.isEmpty()) return disk;
        var grid = disk.get();
        // These ports subscribe only to exact complete cache identities.
        // Keep recent nonmatching candidates on their previous cold path.
        if (grid.canSubscribe(revision, fingerprint)) {
            return grid.revision == revision ? disk : Optional.empty();
        }
        if (!grid.isComplete() || !RingAtlasBatch.supported(grid)
                || grid.samplesByTile.length <= RingAtlasResume.TILES
                || grid.samplesByTile.length > RingAtlasResume.TILES * RingAtlasResume.MAX_GROUPS) {
            return Optional.empty();
        }
        // A fork, rollback or expired history can still share most terrain.
        // Leave one group for the owner to send even if only the revision
        // differs. This also keeps old resume peers on their partial path.
        grid.discardResumeGroup(0);
        grid.revision = 0;
        return disk;
    }

    private static Optional<RingTerrainAtlas> readCache(Path path, RingGeometry geometry,
            long expectedHash, long earliestRevision, long latestRevision, Integer expectedStep) throws IOException {
        try (var file = Files.newInputStream(path);
             DataInputStream input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(file, 32 * 1024)))) {
            if (input.readInt() != MAGIC) throw new IOException("not a RingWorld terrain atlas");
            if (input.readInt() != FORMAT_VERSION) throw new IOException("unsupported terrain atlas version");
            long hash = input.readLong();
            int width = input.readInt();
            int circumference = input.readInt();
            int sampleStep = input.readInt();
            if (width != geometry.widthBlocks() || circumference != geometry.circumferenceBlocks()
                    || hash != expectedHash || !matchesGrid(geometry, sampleStep, input.readInt(), input.readInt())) {
                throw new IOException("terrain atlas does not match this ring world");
            }
            long revision = input.readLong();
            if (revision < 0L) throw new IOException("negative terrain atlas revision");
            if (expectedStep != null && sampleStep != expectedStep) return Optional.empty();
            if (latestRevision >= 0 && (revision < earliestRevision || revision > latestRevision)) {
                return Optional.empty();
            }
            RingTerrainAtlas atlas = new RingTerrainAtlas(geometry, hash, sampleStep);
            atlas.revision = revision;
            var block = ByteBuffer.allocate(PAGE_SIZE * RECORD_BYTES);
            for (int start = 0; start < atlas.cellCount; start += PAGE_SIZE) {
                int count = Math.min(PAGE_SIZE, atlas.cellCount - start);
                block.clear().limit(count * RECORD_BYTES);
                input.readFully(block.array(), 0, block.limit());
                Page page = null;
                for (int i = 0; i < count; i++) {
                    byte flag = block.get();
                    if ((flag & ~1) != 0) throw new IOException("invalid terrain atlas presence flag");
                    if (flag == 0) {
                        block.position(block.position() + RECORD_BYTES - 1);
                        continue;
                    }
                    // Entirely missing pages still share the immutable empty page.
                    if (page == null) page = atlas.writablePage(start);
                    page.present[i] = true;
                    page.heights[i] = block.getShort();
                    page.colors[i] = block.getInt();
                    page.blockLights[i] = block.get();
                    page.sideColors[i] = block.getInt();
                    int index = start + i;
                    atlas.updateFingerprint(index % atlas.columns, index / atlas.columns, sampleFingerprint(index, page, i));
                    atlas.changePresence(index % atlas.columns, index / atlas.columns, 1);
                }
            }
            if (input.read() != -1) throw new IOException("trailing terrain atlas data");
            return Optional.of(atlas);
        }
    }

    /**
     * Loads the authoritative dimension-owned atlas or migrates a validated
     * legacy root atlas exactly once. An invalid authoritative file never
     * falls back to legacy state, and a legacy file is copied only after its
     * geometry and world hash have passed {@link #load}.
     */
    public static StorageLoad loadStorage(Path currentPath, Path legacyPath,
                                          RingGeometry expectedGeometry, long expectedHash) {
        return readStorage(currentPath, legacyPath, expectedGeometry, expectedHash, null);
    }

    public static StorageLoad loadStorage(Path currentPath, Path legacyPath,
                                          RingGeometry expectedGeometry, long expectedHash,
                                          int expectedSampleStep) {
        return readStorage(currentPath, legacyPath, expectedGeometry, expectedHash, expectedSampleStep);
    }

    private static StorageLoad readStorage(Path currentPath, Path legacyPath,
            RingGeometry expectedGeometry, long expectedHash, Integer requiredStep) {
        int expectedSampleStep = requiredStep == null ? SAMPLE_STEP_BLOCKS : requiredStep;
        if (Files.exists(currentPath)) {
            try {
                return new StorageLoad(
                        readCache(currentPath, expectedGeometry, expectedHash, -1L, -1L, requiredStep)
                                .orElseThrow(() -> new IOException("wrong terrain atlas sample step")),
                        StorageStatus.CURRENT);
            } catch (IOException | IllegalArgumentException | ArithmeticException exception) {
                return new StorageLoad(
                        new RingTerrainAtlas(expectedGeometry, expectedHash, expectedSampleStep),
                        StorageStatus.INVALID_CURRENT);
            }
        }
        if (Files.isRegularFile(legacyPath)) {
            try {
                RingTerrainAtlas migrated = readCache(legacyPath, expectedGeometry, expectedHash, -1L, -1L, requiredStep)
                        .orElseThrow(() -> new IOException("wrong legacy terrain atlas sample step"));
                migrated.save(currentPath);
                return new StorageLoad(migrated, StorageStatus.MIGRATED_LEGACY);
            } catch (IOException | IllegalArgumentException | ArithmeticException exception) {
                return new StorageLoad(
                        new RingTerrainAtlas(expectedGeometry, expectedHash, expectedSampleStep),
                        StorageStatus.INVALID_LEGACY);
            }
        }
        return new StorageLoad(
                new RingTerrainAtlas(expectedGeometry, expectedHash, expectedSampleStep),
                StorageStatus.FRESH);
    }

    public long firstMissingChunkIndex() {
        int chunksAlong = geometry.circumferenceChunks();
        int chunksAcross = geometry.widthChunks();
        for (int chunkX = 0; chunkX < chunksAlong; chunkX++) {
            for (int chunkRow = 0; chunkRow < chunksAcross; chunkRow++) {
                if (!isChunkPresent(chunkX, chunkRow)) {
                    return (long)chunkX * chunksAcross + chunkRow;
                }
            }
        }
        return (long)chunksAlong * chunksAcross;
    }

    /** First Atlas row with its sample centre at or beyond this world Z boundary. */
    public int firstSampleRowAt(int blockZ) {
        int offset = blockZ - geometry.minWidthZ() - sampleStep / 2;
        return clampInt(ceilDiv(offset, sampleStep), 0, rows);
    }

    public boolean isChunkPresent(int chunkX, int chunkRow) {
        if (chunkRow < 0 || chunkRow >= geometry.widthChunks()) return false;
        int canonicalX = Math.floorMod(chunkX, geometry.circumferenceChunks());
        return missingByChunk[canonicalX * geometry.widthChunks() + chunkRow] == 0;
    }

    public long presentChunkCount() { return completeChunks; }

    private void changePresence(int column, int row, int delta) {
        int chunkX = (column * sampleStep) >> 4;
        int chunkZ = (geometry.minWidthZ() + row * sampleStep + sampleStep / 2) >> 4;
        int chunk = chunkX * geometry.widthChunks() + chunkZ - geometry.minChunkZ();
        if (missingByChunk[chunk] == 0) completeChunks--;
        missingByChunk[chunk] -= delta;
        if (missingByChunk[chunk] == 0) completeChunks++;
        int tile = (row / TILE_SIZE) * tileColumns() + column / TILE_SIZE;
        samplesByTile[tile] += delta;
        populatedTiles.set(tile, samplesByTile[tile] != 0);
        presentCount += delta;
    }

    private void resetCoverage() {
        int across = geometry.widthChunks();
        completeChunks = 0;
        for (int row = 0; row < across; row++) {
            int z = (geometry.minChunkZ() + row) * 16;
            missingByChunk[row] = (short)((firstSampleRowAt(z + 16) - firstSampleRowAt(z)) * (16 / sampleStep));
            if (missingByChunk[row] == 0) completeChunks += geometry.circumferenceChunks();
        }
        for (int i = across; i < missingByChunk.length; i += across) {
            System.arraycopy(missingByChunk, 0, missingByChunk, i, across);
        }
    }

    public void clear() {
        Arrays.fill(pages, EMPTY);
        writable.clear();
        presentCount = 0;
        contentFingerprint = 0;
        Arrays.fill(resumeFingerprints, 0L);
        populatedTiles.clear();
        Arrays.fill(samplesByTile, (short)0);
        resetCoverage();
    }

    // Most render and capture accesses are already in the canonical
    // interval. Keep full floor-mod semantics at both sides of the wrap.
    int wrapColumn(int column) {
        return column >= 0 && column < columns ? column : Math.floorMod(column, columns);
    }

    private int index(int column, int row) { return row * columns + column; }

    private void checkTile(int tileX, int tileZ) {
        if (tileX < 0 || tileX >= tileColumns() || tileZ < 0 || tileZ >= tileRows()) {
            throw new IndexOutOfBoundsException("terrain atlas tile outside metadata");
        }
    }

    private static int divideCeil(int value, int divisor) {
        return (value + divisor - 1) / divisor;
    }

    private static int clampColor(double value) {
        return Math.max(0, Math.min(255, (int)Math.round(value)));
    }

    private interface SampleFactory<T> {
        T create(double height, int color, double blockLight, double coverage, double waterCoverage);
        T missing();
    }

    private static final SampleFactory<SurfaceSample> IMMUTABLE_SAMPLE_FACTORY = new SampleFactory<>() {
        public SurfaceSample create(double height, int color, double blockLight, double coverage, double waterCoverage) {
            return new SurfaceSample(height, color, blockLight, coverage, waterCoverage);
        }
        public SurfaceSample missing() { return SurfaceSample.MISSING; }
    };

    /** One worker-owned sample sink; contains only primitive values and its own receiver. */
    public static final class MutableSurfaceSample {
        private double height = RingGeometry.SURFACE_Y;
        private int color = -1;
        private double blockLight;
        private double coverage;
        private double waterCoverage;
        private final SampleFactory<Void> receiver = new SampleFactory<>() {
            public Void create(double height, int color, double blockLight, double coverage, double waterCoverage) {
                MutableSurfaceSample.this.height = height;
                MutableSurfaceSample.this.color = color;
                MutableSurfaceSample.this.blockLight = blockLight;
                MutableSurfaceSample.this.coverage = coverage;
                MutableSurfaceSample.this.waterCoverage = waterCoverage;
                return null;
            }
            public Void missing() { return create(RingGeometry.SURFACE_Y, -1, 0.0, 0.0, 0.0); }
        };
        public double height() { return height; }
        public int color() { return color; }
        public double blockLight() { return blockLight; }
        public double coverage() { return coverage; }
        public double waterCoverage() { return waterCoverage; }
        public boolean present() { return color >= 0 && coverage > 0.0; }
    }

    public record SurfaceSample(double height, int color, double blockLight, double coverage,
                                double waterCoverage) {
        public SurfaceSample(double height, int color, double blockLight, double coverage) {
            this(height, color, blockLight, coverage, 0.0);
        }
        public static final SurfaceSample MISSING = new SurfaceSample(
                RingGeometry.SURFACE_Y, -1, 0.0, 0.0);
        public boolean present() { return color >= 0 && coverage > 0.0; }
    }

    public record StorageLoad(RingTerrainAtlas atlas, StorageStatus status) { }

    public enum StorageStatus {
        CURRENT,
        MIGRATED_LEGACY,
        FRESH,
        INVALID_CURRENT,
        INVALID_LEGACY
    }

    private static int ceilDiv(long n, int d) { return Math.toIntExact(-Math.floorDiv(-n, d)); }
    private static int clampInt(long x, int min, int max) { return (int)Math.max(min, Math.min(max, x)); }
}
