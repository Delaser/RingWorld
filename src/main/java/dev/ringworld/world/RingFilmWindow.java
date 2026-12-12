package dev.ringworld.world;

import java.lang.ref.WeakReference;
import net.minecraft.server.level.ServerLevel;

/** Only the opt-in integrated circuit fixture opens this extra chunk delivery margin.
 * Rendering, terrain LOD, and simulation distances are unchanged. */
public final class RingFilmWindow {
    public static final int MARGIN = 8;
    private static volatile WeakReference<ServerLevel> filming;

    private RingFilmWindow() {}

    public static void start(ServerLevel level) {
        if (!level.getServer().isSingleplayer() || !Boolean.getBoolean("ringworld.trainCircuit")
                || !Boolean.getBoolean("ringworld.createCompatTrainGameplay"))
            throw new IllegalStateException("Expected an isolated circuit");
        filming = new WeakReference<>(level);
    }

    public static boolean active() {
        var current = filming;
        return current != null && current.get() != null;
    }

    public static int watchRadius(ServerLevel level, int radius) {
        var current = filming;
        return current != null && current.get() == level ? radius + MARGIN : radius;
    }

    public static void stop() {
        filming = null;
    }
}
