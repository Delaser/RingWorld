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

    // A changed public API must not be mistaken for an unmodified client.
    // Probe resources once without loading or initializing the optional renderer.
    private static final boolean EXPECT_TRACKER =
            SodiumChartTracker.class.getClassLoader().getResource("net/caffeinemc/mods/sodium/client/SodiumClientMod.class") != null
            || SodiumChartTracker.class.getClassLoader().getResource("net/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer.class") != null;

    public static ChartParticipant forShift(ClientLevel level) {
        ChartParticipant participant = resolve(level, EXPECT_TRACKER);
        if (participant == null || participant == VANILLA) return participant;
        return shift -> {
            participant.ringworld$shiftChart(shift);
            refresh = new WeakReference<>(level);
        };
    }

    static ChartParticipant resolve(Object level, boolean expectTracker) {
        try {
            // Call the level's public tracker contract, never a global instance.
            var accessor = level.getClass().getMethod("sodium$getTracker");
            if (java.lang.reflect.Modifier.isStatic(accessor.getModifiers())) return null;
            Object tracker = accessor.invoke(level);
            return tracker instanceof ChartParticipant participant ? participant : null;
        } catch (NoSuchMethodException absent) {
            return expectTracker ? null : VANILLA;
        } catch (ReflectiveOperationException | SecurityException | LinkageError unavailable) {
            return null;
        }
    }
}
