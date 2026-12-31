package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.LongCollection;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * An idle, never-meshed air section is just a node in the occlusion graph.
 * Re-key those nodes on the render thread during one complete, disjoint
 * translation. Non-air and working sections keep the normal retirement path.
 */
public final class SodiumAirGraph {
    public interface Node {
        int getAdjacentMask();
        int getLastSubmittedFrame();
        void ringworld$translateAir(int x, int z);
    }

    public interface Anchor {
        void ringworld$anchorAt(int x, int z);
    }

    private final RingChartShift shift;
    private final LongCollection before, after, ready;
    private Hooks hooks;
    private boolean checked;

    SodiumAirGraph(RingChartShift shift, LongCollection before, LongCollection after, LongCollection ready) {
        this.shift = shift;
        this.before = before;
        this.after = after;
        this.ready = ready;
    }

    public static SodiumAirGraph current(ClientLevel level) {
        return SodiumMeshBridge.air(level);
    }

    boolean paired(int height, Long2ReferenceMap<?> sections, int minY) {
        if (height <= 1 || height > Long.SIZE || (long) before.size() * height != sections.size()
                || after.size() != before.size() || ready.size() != after.size()) return false;
        var iterator = before.iterator();
        while (iterator.hasNext()) {
            long key = iterator.nextLong();
            int x = (int) key, z = (int) (key >> 32);
            long target = ChunkPos.asLong(x + shift.chunkX(), z + shift.chunkZ());
            if (!after.contains(target) || !ready.contains(target)
                    || !sections.containsKey(SectionPos.asLong(x, minY, z))) return false;
        }
        return true;
    }

    // A previously submitted section can retain translucent sort state even
    // after a later build returned EMPTY. Leave it on the native path.
    static boolean untouched(int lastSubmittedFrame, boolean air) {
        return lastSubmittedFrame == -1 && air;
    }

    static boolean idle(Object empty, Object info, Object owner, Object current,
                        int pending, Object token, boolean air) {
        return empty != null && empty == info && current != null && current == owner
                && pending == 0 && token == null && air;
    }

    // Only an earlier region could already have replaced a missing adjacent
    // node. This region and every later one still have their native add pass.
    static boolean reconnect(int x, int z, int adjacency) {
        return adjacency != 63 && ((x & 7) == 0 || (x & 7) == 7 || (z & 7) == 0 || (z & 7) == 7);
    }

    public void translate(MethodHandles.Lookup lookup, Object manager, ClientLevel world,
                          Long2ReferenceMap<Object> sections, int x, int z) {
        int minY = world.getMinSection();
        int height = world.getSectionsCount();
        if (!checked) {
            checked = true;
            if (!paired(height, sections, minY)) return;
            try {
                hooks = Hooks.link(lookup);
            } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
                return;
            }
        }
        if (hooks == null) return;
        int tx = x + shift.chunkX(), tz = z + shift.chunkZ();
        var owner = world.getChunkSource().getChunk(tx, tz, ChunkStatus.FULL, false);
        if (owner == null) return;
        var column = owner.getSections();
        // Leave the bottom section on the native path even in a void column.
        // Its addition also advances the region manager's key offset.
        for (int i = 1; i < height; ++i) {
            long old = SectionPos.asLong(x, minY + i, z);
            Object value = sections.get(old);
            if (!(value instanceof SodiumMeshBridge.Section section) || !(value instanceof Node node)) continue;
            if (!untouched(node.getLastSubmittedFrame(), column[i].hasOnlyAir())) continue;
            long target = SectionPos.asLong(tx, minY + i, tz);
            if (sections.containsKey(target)) continue;
            try {
                if (!idle(hooks.empty, section.ringworld$airInfo(), section.ringworld$owner(), owner,
                        (int) hooks.pending.invokeExact(value), hooks.token.invokeExact(value), true)) continue;
                if (!(hooks.region.invokeExact(value) instanceof Anchor region)) continue;
                // The region and local index are invariant under aligned translation.
                // Retirement of a neighbour still disconnects its direct back-link.
                sections.remove(old);
                node.ringworld$translateAir(tx, tz);
                region.ringworld$anchorAt(tx, tz);
                sections.put(target, value);
                if (reconnect(tx, tz, node.getAdjacentMask())) hooks.connect.invokeExact(manager, value);
            } catch (Throwable failure) {
                throw new IllegalStateException("Cannot translate Sodium air node", failure);
            }
        }
    }

    private record Hooks(Object empty, MethodHandle pending, MethodHandle token, MethodHandle region,
                         MethodHandle connect) {
        static Hooks link(MethodHandles.Lookup lookup) throws ReflectiveOperationException {
            var loader = lookup.lookupClass().getClassLoader();
            String root = "net.caffeinemc.mods.sodium.client.render.chunk.";
            var info = Class.forName(root + "data.BuiltSectionInfo", false, loader);
            var section = Class.forName(root + "RenderSection", false, loader);
            return new Hooks(info.getField("EMPTY").get(null), lookup.unreflect(section.getMethod("getPendingUpdate"))
                    .asType(MethodType.methodType(int.class, Object.class)),
                    getter(lookup, section, "getRunningJob"), getter(lookup, section, "getRegion"),
                    lookup.findVirtual(lookup.lookupClass(), "connectNeighborNodes", MethodType.methodType(void.class, section))
                            .asType(MethodType.methodType(void.class, Object.class, Object.class)));
        }

        private static MethodHandle getter(MethodHandles.Lookup lookup, Class<?> section, String name)
                throws ReflectiveOperationException {
            return lookup.unreflect(section.getMethod(name)).asType(MethodType.methodType(Object.class, Object.class));
        }
    }
}
