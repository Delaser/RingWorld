package dev.ringworld.platform.neoforge.compat.create610;

import net.minecraft.core.BlockPos;

/** Property-gated observations for the disposable real targeting fixture. */
public final class RingCreate610TrackTargetingDiagnostics {
    private static final boolean ENABLED = Boolean.getBoolean(
            "ringworld.createCompatTrainTargetingClient");
    private static volatile Observation latest;

    private RingCreate610TrackTargetingDiagnostics() { }

    public static void recordPreview(BlockPos canonical, BlockPos presentation) {
        if (ENABLED) latest = new Observation(canonical, presentation);
    }

    public static Observation latest() {
        return latest;
    }

    public static void clear() {
        latest = null;
    }

    public record Observation(BlockPos canonical, BlockPos presentation) { }
}
