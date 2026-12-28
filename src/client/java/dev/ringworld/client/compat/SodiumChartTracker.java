package dev.ringworld.client.compat;

import dev.ringworld.client.chart.ChartParticipant;
import net.minecraft.client.multiplayer.ClientLevel;

/** Only consulted on an actual shift. No renderer linkage or lookups during normal ticks. */
public final class SodiumChartTracker {
    private SodiumChartTracker() { }

    private static final ChartParticipant VANILLA = shift -> { };

    public static ChartParticipant forShift(ClientLevel level) {
        try {
            // Call the level's public tracker contract, never a global instance.
            Object tracker = level.getClass().getMethod("sodium$getTracker").invoke(level);
            return tracker instanceof ChartParticipant participant ? participant : null;
        } catch (NoSuchMethodException absent) {
            return VANILLA;
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }
}
