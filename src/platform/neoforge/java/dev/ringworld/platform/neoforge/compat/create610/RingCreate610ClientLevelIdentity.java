package dev.ringworld.platform.neoforge.compat.create610;

import net.minecraft.world.level.Level;

/** Client-only caller installs one session Level identity; no geometry is retained. */
public final class RingCreate610ClientLevelIdentity {
    private static volatile Level current;

    private RingCreate610ClientLevelIdentity() { }

    public static void install(Level level) {
        current = level;
    }

    public static boolean owns(Level level) {
        return level != null && current == level;
    }

    public static void clear() {
        current = null;
    }
}
