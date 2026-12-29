package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongCollection;
import java.lang.ref.WeakReference;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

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
        void ringworld$refreshMesh();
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

    private static LevelChunk owner(ClientLevel level, int x, int z) {
        return level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
    }

    static final class Batch {
        final Object token = new Object();
        final WeakReference<ClientLevel> level;
        final WeakReference<Ready> tracker;
        final Long2ObjectOpenHashMap<WeakReference<LevelChunk>> owners = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Object> metadata = new Long2ObjectOpenHashMap<>();
        RingChartShift shift;

        Batch(ClientLevel level, Ready tracker) {
            this.level = new WeakReference<>(level);
            this.tracker = new WeakReference<>(tracker);
            for (var it = tracker.getReadyChunks().iterator(); it.hasNext();) {
                long pos = it.nextLong();
                var chunk = owner(level, (int) pos, (int) (pos >> 32));
                if (chunk != null) owners.put(pos, new WeakReference<>(chunk));
            }
        }

        boolean retain(Section old) {
            Object info = old.ringworld$meshInfo();
            if (info == null) return false;
            var l = level.get();
            var ready = tracker.get();
            int x = old.getChunkX(), y = old.getChunkY(), z = old.getChunkZ();
            var prior = owners.get(ChunkPos.pack(x, z));
            if (prior == null || l == null || ready == null) return false;
            x += shift.chunkX();
            z += shift.chunkZ();
            var chunk = owner(l, x, z);
            if (chunk == null || !keep(prior.get(), chunk, ready.getReadyChunks().contains(ChunkPos.pack(x, z)),
                    chunk.getSections()[l.getSectionIndexFromSectionY(y)].hasOnlyAir())) return false;
            metadata.put(SectionPos.asLong(x, y, z), info);
            return true;
        }
    }

    private static Batch pending;
    private static Batch armed;
    private static Batch active;

    static Batch snapshot(ClientLevel level, Object participant) {
        return participant instanceof Ready ready ? new Batch(level, ready) : null;
    }

    static void request(Batch batch, RingChartShift shift) {
        // A second translation before the renderer sees the first one cannot
        // safely claim the old unloads. Fall back to the full terrain pass.
        boolean repeated = pending != null && batch != null && pending.level.refersTo(batch.level.get());
        pending = null;
        if (batch != null && !repeated && aligned(shift) && !batch.owners.isEmpty()) {
            batch.shift = shift;
            pending = batch;
        }
    }

    static boolean arm(ClientLevel level) {
        armed = pending != null && pending.level.refersTo(level) ? pending : null;
        pending = null;
        return armed != null;
    }

    public static void open(Ready tracker) {
        active = armed != null && armed.tracker.refersTo(tracker) ? armed : null;
        armed = null;
    }

    public static void close() {
        active = null;
    }

    public static boolean retain(Section section) {
        return active != null && active.retain(section);
    }

    public static boolean has(int x, int y, int z) {
        return active != null && active.metadata.containsKey(SectionPos.asLong(x, y, z));
    }

    public static Object take(Section section) {
        return active == null ? null : active.metadata.remove(SectionPos.asLong(
                section.getChunkX(), section.getChunkY(), section.getChunkZ()));
    }
}
