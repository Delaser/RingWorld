package dev.ringworld.client.chunk;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;

/**
 * Render-thread index into vanilla's deferred light work for one client level.
 * A block update may otherwise create a section before the initial light packet
 * enables the column. Never drain unrelated chunks or run a packet twice.
 */
public final class RingPendingChunkLight {
    public interface Owner {
        RingPendingChunkLight ringworld$pendingLight();
    }

    private final Long2ObjectOpenHashMap<ArrayDeque<Runnable>> pending = new Long2ObjectOpenHashMap<>();

    public Runnable schedule(long key, Runnable action) {
        ArrayDeque<Runnable> column = pending.computeIfAbsent(key, ignored -> new ArrayDeque<>(2));
        column.addLast(action);
        // Vanilla polls these wrappers in packet order. An early drain detaches
        // this queue, so even a reload at the same key gets a distinct queue.
        return () -> {
            Runnable next = column.pollFirst();
            if (next == null) return;
            if (column.isEmpty()) pending.remove(key);
            next.run();
        };
    }

    public void beforeEdit(long key) {
        ArrayDeque<Runnable> column = pending.remove(key);
        if (column == null) return;
        while (!column.isEmpty()) column.removeFirst().run();
    }
}
