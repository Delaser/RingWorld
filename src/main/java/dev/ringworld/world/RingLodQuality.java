package dev.ringworld.world;

import java.util.BitSet;

/** Local display choices. These IDs are not saved generation settings or network values. */
public enum RingLodQuality {
    LOW("low", 8, 4096, 1024, 8),
    MEDIUM("medium", 2, 16384, 1024, 4),
    HIGH("high", 1, 32768, 2048, 1),
    ULTRA("ultra", 1, 32768, 2048, 1);

    private final String command;
    private final int sampleStep, columns, rows, meshStep;
    RingLodQuality(String command, int sampleStep, int columns, int rows, int meshStep) {
        this.command = command; this.sampleStep = sampleStep;
        this.columns = columns; this.rows = rows; this.meshStep = meshStep;
    }
    public String command() { return command; }
    public String label() { return command.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + command.substring(1); }
    public RingLodQuality next() { return values()[(ordinal() + 1) % values().length]; }
    public int sampleStep() { return sampleStep; }
    public int meshStep() { return meshStep; }
    public boolean usesSplitSurface() { return this == MEDIUM || this == HIGH || this == ULTRA; }
    public RingRenderProfile profile(RingGeometry geometry, double distance) {
        return profile(geometry, distance, Integer.MAX_VALUE);
    }
    public RingRenderProfile profile(RingGeometry geometry, double distance, int textureLimit) {
        return RingRenderProfile.create(geometry, distance,
                Math.min(columns, textureLimit), Math.min(rows, textureLimit), meshStep);
    }
    /** Retains captured colour/height anchors and averages water coverage over each footprint. */
    public RingTerrainAtlas displaySnapshot(RingTerrainAtlas source) {
        if (!source.isComplete() || sampleStep <= source.sampleStep()) return source.snapshot();
        var result = new RingTerrainAtlas(source.geometry(), source.worldHash(), sampleStep);
        for (int row = 0; row < result.rows(); row++) {
            for (int col = 0; col < result.columns(); col++) copySample(source, result, col, row);
        }
        return result;
    }

    /** A single changed block anywhere in the footprint can alter water
     * coverage. Deduplicate coarse samples before visiting their source blocks. */
    BitSet changedSamples(RingTerrainAtlas source, RingTerrainAtlas display, BitSet changes) {
        int scale = display.sampleStep() / source.sampleStep();
        if (scale == 1) return changes;
        var samples = new BitSet();
        for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1)) {
            int col = (i % source.columns()) / scale;
            int row = (i / source.columns()) / scale;
            samples.set(row * display.columns() + col);
        }
        return samples;
    }

    RingTerrainAtlas refreshSamples(RingTerrainAtlas source, RingTerrainAtlas previous, BitSet samples) {
        if (samples.isEmpty()) return previous;
        var result = previous.snapshot();
        for (int i = samples.nextSetBit(0); i >= 0; i = samples.nextSetBit(i + 1)) {
            copySample(source, result, i % result.columns(), i / result.columns());
        }
        return result;
    }

    private void copySample(RingTerrainAtlas source, RingTerrainAtlas result, int col, int row) {
        int sourceRow = Math.min(source.rows() - 1, (row * sampleStep + sampleStep / 2) / source.sampleStep());
        int sourceCol = Math.min(source.columns() - 1, (col * sampleStep + sampleStep / 2) / source.sampleStep());
        result.putCell(col, row, source.cellHeight(sourceCol, sourceRow),
                source.cellColor(sourceCol, sourceRow), source.cellBlockLight(sourceCol, sourceRow),
                source.cellSideColor(sourceCol, sourceRow), waterCoverage(source, col, row), source.cellLayer(sourceCol, sourceRow));
    }

    private int waterCoverage(RingTerrainAtlas source, int column, int row) {
        int scale = sampleStep / source.sampleStep();
        int sum = 0, count = 0;
        if (scale == 2 && 2 * column + 1 < source.columns() && 2 * row + 1 < source.rows()) {
            int x = 2 * column, z = 2 * row;
            sum = source.cellWaterCoverage(x, z) + source.cellWaterCoverage(x + 1, z)
                    + source.cellWaterCoverage(x, z + 1) + source.cellWaterCoverage(x + 1, z + 1);
            if (sum == 0 || sum == 60) return sum / 4;
            return clampInt((sum + 2) / 4, 1, 14);
        }
        for (int z = row * scale; z < Math.min(source.rows(), (row + 1) * scale); z++) {
            for (int x = column * scale; x < Math.min(source.columns(), (column + 1) * scale); x++) {
                sum += source.cellWaterCoverage(x, z);
                count++;
            }
        }
        if (sum == 0 || sum == count * 15) return sum == 0 ? 0 : 15;
        // Keep even a single wet or dry block distinguishable at Low.
        return clampInt((int)Math.round((double)sum / count), 1, 14);
    }
    /** Replaces an exclusively owned complete display buffer; never share it with an active build. */
    public void copyDisplaySnapshotTo(RingTerrainAtlas source, RingTerrainAtlas destination) {
        if (!source.isComplete() || sampleStep <= source.sampleStep() || source == destination
                || !source.geometry().equals(destination.geometry())
                || source.worldHash() != destination.worldHash() || destination.sampleStep() != sampleStep) {
            throw new IllegalArgumentException("complete source and separate matching reduced display buffer required");
        }
        for (int row = 0; row < destination.rows(); row++) {
            int sourceRow = Math.min(source.rows() - 1, (row * sampleStep + sampleStep / 2) / source.sampleStep());
            for (int col = 0; col < destination.columns(); col++) {
                int sourceCol = Math.min(source.columns() - 1, (col * sampleStep + sampleStep / 2) / source.sampleStep());
                destination.putCell(col, row, source.cellHeight(sourceCol, sourceRow),
                        source.cellColor(sourceCol, sourceRow), source.cellBlockLight(sourceCol, sourceRow),
                        source.cellSideColor(sourceCol, sourceRow), waterCoverage(source, col, row), source.cellLayer(sourceCol, sourceRow));
            }
        }
    }

    private static int clampInt(long x, int min, int max) { return (int)Math.max(min, Math.min(max, x)); }
}
