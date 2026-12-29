package dev.ringworld.client.compat;

import dev.ringworld.client.chart.ChartParticipant;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import net.minecraft.client.Camera;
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
                SodiumMeshBridge.request(level, tracker, shift);
                refresh = new WeakReference<>(level);
            };
        } catch (NoSuchMethodException absent) {
            return hasRenderer(level.getClass().getClassLoader()) ? null : VANILLA;
        } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            return null;
        }
    }

    public static final String VISIBLE_CALL =
            "Lme/jellysquid/mods/sodium/client/render/chunk/occlusion/OcclusionCuller;findVisible("
            + "Lme/jellysquid/mods/sodium/client/render/chunk/occlusion/OcclusionCuller$Visitor;"
            + "Lme/jellysquid/mods/sodium/client/render/viewport/Viewport;FZI)V";

    public interface LimitedBuild {
        void ringworld$preparing(boolean preparing);
    }

    // Only the visibility walk may borrow a distinct id. Embeddium rejects
    // mesh uploads with a build time below the section's last built frame.
    public static int visibilityFrame(int frame, boolean preparing) {
        return preparing ? frame ^ Integer.MIN_VALUE : frame;
    }

    public static float searchDistance(float distance, boolean preparing) {
        return preparing ? Math.min(distance, 128.0f) : distance;
    }

    /** Called only when the legacy renderer drains its async tasks on a translated frame. */
    public static void prepareLists(MethodHandles.Lookup lookup, Object renderer, Camera camera,
                                    Object viewport, int frame, boolean spectator) {
        Class<?> owner = lookup.lookupClass();
        String root = "me.jellysquid.mods.sodium.client.render.";
        try {
            Class<?> manager = Class.forName(root + "chunk.RenderSectionManager", false, owner.getClassLoader());
            Class<?> view = Class.forName(root + "viewport.Viewport", false, owner.getClassLoader());
            prepareLists(lookup, renderer, manager, Camera.class, view, camera, viewport, frame, spectator);
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            // Different renderer layout. Its normal immediate path still runs.
        } catch (Throwable failure) {
            throw new IllegalStateException("Failed to prepare translated terrain", failure);
        }
    }

    static void prepareLists(MethodHandles.Lookup lookup, Object renderer, Class<?> manager,
                             Class<?> cameraType, Class<?> viewType, Object camera, Object viewport,
                             int frame, boolean spectator) throws Throwable {
        var getter = lookup.findGetter(lookup.lookupClass(), "renderSectionManager", manager);
        var update = lookup.findVirtual(manager, "update",
                MethodType.methodType(void.class, cameraType, viewType, int.class, boolean.class));
        var dirty = lookup.findVirtual(manager, "markGraphDirty", MethodType.methodType(void.class));
        Object sections = getter.invoke(renderer);
        if (!(sections instanceof LimitedBuild limited)) return;
        // The visibility walker deduplicates by frame id. Keep the actual id
        // available for the post-upload traversal in the same display frame.
        limited.ringworld$preparing(true);
        try {
            update.invoke(sections, camera, viewport, frame, spectator);
        } finally {
            limited.ringworld$preparing(false);
            dirty.invoke(sections);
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
