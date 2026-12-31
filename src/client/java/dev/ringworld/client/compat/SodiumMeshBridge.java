package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongCollection;
import java.util.ArrayList;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ChunkStatus;

/**
 * Preserve resident GPU slots through one paired tracker event batch.
 * All work runs on the render thread. Old renderer sections, jobs and sort
 * state still retire normally. New sections still queue their own rebuild.
 */
public final class SodiumMeshBridge {
    private SodiumMeshBridge() {}

    public interface Ready {
        LongCollection getReadyChunks();
    }

    public interface Section {
        int getChunkX();
        int getChunkY();
        int getChunkZ();
        Object ringworld$meshInfo();
        void ringworld$own(LevelChunk owner);
        LevelChunk ringworld$owner();
    }

    // Only private lookup keys are periodic. All region coordinates exposed
    // to the renderer remain in the current client chart. SectionPos packs
    // exactly 22 horizontal bits, so even repeated shifts cannot overflow.
    public static final class Keys {
        private static final int MASK = (1 << 22) - 1;
        private Object batch;
        private int x, z;

        void translate(Object token, RingChartShift shift) {
            if (token != batch) {
                batch = token;
                x = (x + (shift.dx() >> 7)) & MASK;
                z = (z + (shift.dz() >> 7)) & MASK;
            }
        }

        public long key(long key) {
            Batch b = active;
            if (b != null) translate(b.token, b.shift);
            if ((x | z) == 0) return key;
            return SectionPos.asLong(SectionPos.x(key) - x, SectionPos.y(key), SectionPos.z(key) - z);
        }
    }

    static boolean aligned(RingChartShift shift) {
        return (shift.dx() | shift.dz()) != 0 && ((shift.dx() | shift.dz()) & 127) == 0;
    }

    static boolean keep(Object before, Object after, boolean ready, boolean air) {
        return before != null && before == after && ready && !air;
    }

    public static final class Slot {
        final Object info;
        final ArrayList<Runnable> release = new ArrayList<>(3);
        Slot(Object info) { this.info = info; }
        public void defer(Runnable free) { release.add(free); }
        void discard() { release.forEach(Runnable::run); }
    }

    private static final class Batch {
        final Object token = new Object();
        final WeakReference<ClientLevel> level;
        final WeakReference<Ready> tracker;
        final Long2ObjectOpenHashMap<Slot> slots = new Long2ObjectOpenHashMap<>(256);
        final RingChartShift shift;
        LongCollection loads, ready;
        // Resolve the adapter once per dispatch. This handle is unbound and
        // does not retain the old region, renderer, or any section owners.
        java.lang.invoke.MethodHandle update;
        int installed;
        EmbeddiumAirGraph air;

        Batch(ClientLevel level, Ready tracker, RingChartShift shift) {
            this.level = new WeakReference<>(level);
            this.tracker = new WeakReference<>(tracker);
            this.shift = shift;
        }

        Slot retain(Section old) {
            Object info = old.ringworld$meshInfo();
            if (info == null) return null;
            var l = level.get();
            if (l == null) return null;
            int x = old.getChunkX() + shift.chunkX();
            int y = old.getChunkY();
            int z = old.getChunkZ() + shift.chunkZ();
            long pos = ChunkPos.asLong(x, z);
            if (!loads.contains(pos)) return null;
            var chunk = l.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (chunk == null || !keep(old.ringworld$owner(), chunk, ready.contains(pos),
                    chunk.getSections()[l.getSectionIndexFromSectionY(y)].hasOnlyAir())) return null;
            var slot = new Slot(info);
            slots.put(SectionPos.asLong(x, y, z), slot);
            return slot;
        }
    }

    private static Batch pending;
    private static Batch armed;
    private static Batch active;
    private static boolean installed;

    static void request(ClientLevel level, Object participant, RingChartShift shift) {
        // Repeated translations before rendering have coalesced tracker events.
        // Keep the full terrain pass until the next setup in this case.
        boolean repeated = pending != null && pending.level.refersTo(level);
        pending = participant instanceof Ready ready ? new Batch(level, ready,
                !repeated && aligned(shift) ? shift : RingChartShift.NONE) : null;
    }

    public static void arm(ClientLevel level, boolean immediate) {
        armed = !immediate && pending != null && pending.level.refersTo(level)
                && pending.shift != RingChartShift.NONE ? pending : null;
        pending = null;
        installed = false;
    }

    public static void reset() {
        pending = armed = active = null;
        installed = false;
    }

    public static boolean consumeInstalled() {
        boolean result = installed;
        armed = null;
        installed = false;
        return result;
    }

    public static boolean armed(Ready tracker) {
        return armed != null && armed.tracker.refersTo(tracker);
    }

    public static void dispatch(LongCollection unloads, LongCollection loads,
                                Consumer<LongCollection> remove, Consumer<LongCollection> add) {
        Batch batch = armed;
        armed = null;
        batch.loads = loads;
        batch.ready = batch.tracker.get().getReadyChunks();
        active = batch;
        try {
            transfer(batch.shift, unloads, loads, remove, add, () -> {
                if (unloads.size() == loads.size() && loads.size() == batch.ready.size()) {
                    batch.air = new EmbeddiumAirGraph(batch.shift, unloads, loads, batch.ready);
                }
            });
            installed = active == batch && batch.installed > 0 && batch.slots.isEmpty();
        } finally {
            active = null;
            // A skipped or interrupted addition must not leave an orphaned slot.
            batch.slots.values().forEach(Slot::discard);
        }
    }

    private static final class Region {
        final LongArrayList before = new LongArrayList(64);
        final LongArrayList after = new LongArrayList(64);
    }

    // Keep Sodium's section table populated while the chart moves. Draining the
    // entire view first repeatedly shrinks and regrows that table. Retire a full
    // 8x8 region before reusing its slots. No old/new graph edges may touch.
    static void transfer(RingChartShift shift, LongCollection unloads, LongCollection loads,
                         Consumer<LongCollection> remove, Consumer<LongCollection> add) {
        transfer(shift, unloads, loads, remove, add, () -> {});
    }

    static EmbeddiumAirGraph air(ClientLevel level) {
        return active != null && active.level.refersTo(level) ? active.air : null;
    }

    private static void transfer(RingChartShift shift, LongCollection unloads, LongCollection loads,
                                 Consumer<LongCollection> remove, Consumer<LongCollection> add, Runnable disjoint) {
        if (unloads.size() >= 128 && loads.size() >= 128 && aligned(shift)) {
            var groups = new Long2ObjectOpenHashMap<Region>();
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (int pass = 0; pass < 2; pass++) {
                var it = (pass == 0 ? unloads : loads).iterator();
                while (it.hasNext()) {
                    long key = it.nextLong();
                    int x = (int) key - (pass == 0 ? 0 : shift.chunkX());
                    int z = (int) (key >> 32) - (pass == 0 ? 0 : shift.chunkZ());
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minZ = Math.min(minZ, z);
                    maxZ = Math.max(maxZ, z);
                    long regionKey = ChunkPos.asLong(x >> 3, z >> 3);
                    Region region = groups.computeIfAbsent(regionKey, k -> new Region());
                    (pass == 0 ? region.before : region.after).add(key);
                }
            }
            if (Math.abs(shift.chunkX()) > (long) maxX - minX + 1
                    || Math.abs(shift.chunkZ()) > (long) maxZ - minZ + 1) {
                disjoint.run();
                for (Region region : groups.values()) {
                    if (!region.before.isEmpty()) remove.accept(region.before);
                    if (!region.after.isEmpty()) add.accept(region.after);
                }
                return;
            }
        }
        remove.accept(unloads);
        add.accept(loads);
    }

    public static Slot retain(Section section) {
        return active == null ? null : active.retain(section);
    }

    /** Reuse metadata only until the ordinary initial build updates this new section. */
    public static void restore(java.lang.invoke.MethodHandles.Lookup lookup, Object manager, Section section) {
        Object info = take(section);
        if (info == null) return;
        try {
            var batch = active;
            if (batch.update == null) {
                batch.update = lookup.findVirtual(lookup.lookupClass(), "updateSectionInfo",
                        java.lang.invoke.MethodType.methodType(void.class, section.getClass(), info.getClass()));
            }
            batch.update.invoke(manager, section, info);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot restore section render data", failure);
        }
    }

    private static Object take(Section section) {
        if (active == null || active.slots.isEmpty()) return null;
        var slot = active.slots.remove(SectionPos.asLong(section.getChunkX(), section.getChunkY(), section.getChunkZ()));
        if (slot == null) return null;
        active.installed++;
        return slot.info;
    }
}
