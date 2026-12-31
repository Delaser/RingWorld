package dev.ringworld.client.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.client.chunk.RingClientChunkMaps;
import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingCameraSpace;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Render-thread handoff. No renderer linkage or reflection on ordinary ticks. */
public final class SodiumChartTracker {
    private SodiumChartTracker() { }

    private static final ChartParticipant VANILLA = shift -> { };

    private static WeakReference<ClientLevel> refresh;

    public interface SecondaryBlocks {
        void ringworld$addBlockData(int x, int z);
    }

    public static void secondaryLoaded(ClientLevel level, ChunkPos pos) {
        Minecraft client = Minecraft.getInstance();
        var eye = client.getCameraEntity();
        if (!(eye instanceof RingCameraSpace.Secondary) || eye.level() != level || eye.isRemoved()
                || client.level != level || client.player == null) return;
        var ring = ClientRingState.terrainGeometry();
        if (ring == null || ExternalChunkSpace.owns(level, ring, pos.x, pos.z)) return;
        var body = RingClientChunkMaps.get(level.getChunkSource());
        if (body == null || body.ringworld$accepts(pos.x, pos.z)) return;
        // The camera storage may be changing radius or recycling a slot.
        // Confirm this exact pair without requesting or generating a chunk.
        var chunk = level.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
        if (chunk == null || !pos.equals(chunk.getPos())) return;
        try {
            Object tracker = level.getClass().getMethod("sodium$getTracker").invoke(level);
            if (tracker instanceof SecondaryBlocks sink) sink.ringworld$addBlockData(pos.x, pos.z);
        } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            // Vanilla and other renderers own their load notifications.
        }
    }

    /** Sodium 0.8 stores independent block (1) and light (2) flags. Never invent light readiness. */
    public static int missingBlockData(int flags) {
        return (flags & 1) == 0 ? 1 : 0;
    }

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
