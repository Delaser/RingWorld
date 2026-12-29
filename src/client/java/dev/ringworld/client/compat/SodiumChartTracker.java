package dev.ringworld.client.compat;

import dev.ringworld.client.chart.ChartParticipant;
import java.lang.ref.WeakReference;
import net.minecraft.client.multiplayer.ClientLevel;

/** Render-thread handoff. No renderer linkage or reflection on ordinary ticks. */
public final class SodiumChartTracker {
    private SodiumChartTracker() { }

    private static final ChartParticipant VANILLA = shift -> { };

    private static final Refresh<ClientLevel> REFRESH = new Refresh<>();

    public static boolean takeRefresh(ClientLevel level, boolean immediate) {
        if (!REFRESH.begin(level)) return false;
        SodiumMeshBridge.arm(level, immediate);
        return true;
    }
    public static boolean awaitingCull(ClientLevel level) { return REFRESH.awaitingCull(level); }
    public static boolean takeCull(ClientLevel level) { return REFRESH.takeCull(level); }

    // Only the first tree pass of the first frame after a translation may block.
    // Older renderers without the tree hook discard the request at the next setup.
    static final class Refresh<T> {
        private WeakReference<T> pending;
        private WeakReference<T> cull;

        void request(T level) { pending = new WeakReference<>(level); }

        boolean begin(T level) {
            cull = null;
            if (pending == null || level == null || !pending.refersTo(level)) return false;
            cull = pending;
            pending = null;
            return true;
        }

        boolean awaitingCull(T level) {
            return cull != null && level != null && cull.refersTo(level);
        }

        boolean takeCull(T level) {
            if (!awaitingCull(level)) return false;
            cull = null;
            return true;
        }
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
            SodiumMeshBridge.request(level, participant, shift);
            REFRESH.request(level);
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
