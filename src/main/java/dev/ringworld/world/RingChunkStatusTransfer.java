package dev.ringworld.world;

import it.unimi.dsi.fastutil.longs.Long2IntMap;

/** Move a renderer’s status flags through its own lifecycle, without unloading world chunks. */
public final class RingChunkStatusTransfer {
    private RingChunkStatusTransfer() { }

    @FunctionalInterface
    public interface Change {
        void apply(int x, int z, int flags);
    }

    public static void move(Long2IntMap statuses, RingChartShift shift, Change remove, Change add) {
        if (statuses.isEmpty() || (shift.dx() == 0 && shift.dz() == 0)) return;
        // A renderer may queue events, update neighbours and mutate the source map
        // synchronously. Take a primitive snapshot before invoking either callback.
        long[] keys = statuses.keySet().toLongArray();
        int[] flags = new int[keys.length];
        for (int i = 0; i < keys.length; ++i) flags[i] = statuses.get(keys[i]);
        for (int i = 0; i < keys.length; ++i) {
            remove.apply((int) keys[i], (int) (keys[i] >>> 32), flags[i]);
        }
        for (int i = 0; i < keys.length; ++i) {
            add.apply((int) keys[i] + shift.chunkX(), (int) (keys[i] >>> 32) + shift.chunkZ(), flags[i]);
        }
    }
}
