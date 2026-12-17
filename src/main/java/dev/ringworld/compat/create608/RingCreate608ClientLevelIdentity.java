package dev.ringworld.compat.create608;

import net.minecraft.world.level.Level;

/** Client-only caller installs one session Level identity; no geometry is retained. */
public final class RingCreate608ClientLevelIdentity {
    private static volatile Level current;
    private static volatile dev.ringworld.world.RingGeometry geometry;
    public static dev.ringworld.world.RingGeometry geometry() { return geometry; }

    private RingCreate608ClientLevelIdentity() { }

    public static void install(Level level, dev.ringworld.world.RingGeometry ring) {
        geometry = ring;
        current = level;
    }

    public static boolean owns(Level level) {
        return level != null && current == level;
    }

    public static void clear() {
        current = null;
        geometry = null;
    }
}
