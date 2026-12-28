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
                refresh = new WeakReference<>(level);
            };
        } catch (NoSuchMethodException absent) {
            return VANILLA;
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }
}
