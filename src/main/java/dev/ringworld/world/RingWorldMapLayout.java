package dev.ringworld.world;

/** RingWorld Map positions in scaled GUI pixels, down to Minecraft's 320 by 240 minimum. */
public record RingWorldMapLayout(int width, int height) {
    public static final int ACTION_Y = 150;
    public static final int GAP = 4;
    private static final int BUTTON = 20;
    private static final int STAGES = RingTerrainPreviewStage.values().length;
    private static final int ROW = BUTTON + GAP;

    public int panel() { return Math.min(360, width - 16); }
    public int left() { return (width - panel()) / 2; }
    public int returnY() { return height - 27; }
    public int technicalY() { return height - 56; }

    // Only the mutually exclusive Pause/Resume and Stop actions ever form a pair.
    private boolean paired() { return ACTION_Y + 2 * ROW > technicalY(); }
    public int actionWidth() { return paired() ? (panel() - GAP) / 2 : panel(); }
    public int stopX() { return left() + panel() - actionWidth(); }
    public int stopY() { return paired() ? ACTION_Y : ACTION_Y + ROW; }

    // A compact detail page takes the place of the summary and controls.
    // Always leave room for every preview stage.
    public boolean compactTechnical() { return technicalY() < 266 + (STAGES + 1) / 2 * 12 + 2 + GAP; }
    public int previewY() { return compactTechnical() ? 128 : 266; }
    public int previewRows() { return compactTechnical() ? STAGES : (STAGES + 1) / 2; }
    public int previewLine(int index) { return previewY() + (compactTechnical() ? index : index / 2) * 12; }
    public int previewX(int index) { return left() + 6 + (compactTechnical() ? 0 : (index % 2) * (panel() / 2)); }

    // On short screens swap the two hint lines in place when details are toggled.
    public boolean compactDisplay() { return 224 + 26 + GAP > returnY(); }
    public int correctionY() { return compactDisplay() ? 141 : 145; }
    public int distanceY() { return correctionY() + ROW; }
    public int detailButtonY() { return distanceY() + ROW; }
    public int detailTextY() { return compactDisplay() ? 113 : 224; }
}
