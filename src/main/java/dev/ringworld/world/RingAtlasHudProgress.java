package dev.ringworld.world;

import java.util.Optional;

/** Small, allocation-light model for the in-game incomplete-Atlas indicator. */
public final class RingAtlasHudProgress {
    private static final String[] GENERATING = labels("Ring Atlas Generating: ");
    private static final String[] DOWNLOADING = labels("Loading Ring Atlas ");

    private RingAtlasHudProgress() { }

    public static Optional<String> label(int presentCells, int totalCells) {
        return label(presentCells, totalCells, false);
    }

    public static Optional<String> label(int presentCells, int totalCells, boolean downloading) {
        if (totalCells <= 0 || presentCells < 0 || presentCells > totalCells) {
            throw new IllegalArgumentException("invalid Ring Atlas progress");
        }
        if (presentCells == totalCells) return Optional.empty();
        int percent = Math.min(99, (int)((long)presentCells * 100L / totalCells));
        return Optional.of((downloading ? DOWNLOADING : GENERATING)[percent]);
    }

    private static String[] labels(String prefix) {
        String[] result = new String[100];
        for (int i = 0; i < result.length; i++) result[i] = prefix + i + "%";
        return result;
    }
}
