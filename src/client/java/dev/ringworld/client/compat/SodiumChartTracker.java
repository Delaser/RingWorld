package dev.ringworld.client.compat;

import dev.ringworld.client.chart.ChartParticipant;
import java.lang.ref.WeakReference;
import net.minecraft.client.multiplayer.ClientLevel;

/** Render-thread handoff. No renderer linkage or reflection on ordinary ticks. */
public final class SodiumChartTracker {
    private SodiumChartTracker() { }

    private static final ChartParticipant VANILLA = shift -> { };

    private static WeakReference<ClientLevel> refresh;

    public static boolean takeRefresh(ClientLevel level) {
        if (refresh == null || level == null || !refresh.refersTo(level)) return false;
        refresh = null;
        return true;
    }

    public static ChartParticipant forShift(ClientLevel level) {
        try {
            // Call the level's public tracker contract, never a global instance.
            Object tracker = level.getClass().getMethod("sodium$getTracker").invoke(level);
            if (!(tracker instanceof ChartParticipant participant)) return null;
            return shift -> {
                participant.ringworld$shiftChart(shift);
                SodiumMeshBridge.request(level, participant, shift);
                refresh = new WeakReference<>(level);
            };
        } catch (NoSuchMethodException absent) {
            return hasRenderer(level.getClass().getClassLoader()) ? null : VANILLA;
        } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            return null;
        }
    }

    // A changed accessor must not silently enable a vanilla-only rebase.
    static boolean hasRenderer(ClassLoader loader) {
        for (String root : new String[] {"net.caffeinemc.mods.sodium", "me.jellysquid.mods.sodium",
                "org.embeddedt.embeddium"}) {
            try {
                Class.forName(root + ".client.render.SodiumWorldRenderer", false, loader);
                return true;
            } catch (ClassNotFoundException absent) {
                // Check the next supported namespace.
            } catch (LinkageError | SecurityException incompatible) {
                return true;
            }
        }
        return false;
    }
}
