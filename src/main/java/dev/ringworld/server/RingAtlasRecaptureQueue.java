package dev.ringworld.server;

import dev.ringworld.world.RingAtlasSurfaceInvalidation.Cell;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Exact Atlas-cell work bounded by the dimensions of the world-owned Atlas. */
final class RingAtlasRecaptureQueue {
    private final int columns;
    private final BitSet pending = new BitSet();
    private final BitSet deferred = new BitSet();
    private int cursor;

    RingAtlasRecaptureQueue(int columns) {
        this.columns = columns;
    }

    void enqueue(Cell cell) {
        pending.set(cell.row() * columns + cell.column());
    }

    void defer(Cell cell) {
        deferred.set(cell.row() * columns + cell.column());
    }

    /** Look up exact work owned by a chunk row without acknowledging it. */
    int nextWorkInRange(int first, int end) {
        int pendingIndex = pending.nextSetBit(first);
        int deferredIndex = deferred.nextSetBit(first);
        int next = pendingIndex < 0 ? deferredIndex : deferredIndex < 0 ? pendingIndex
                : Math.min(pendingIndex, deferredIndex);
        return next < end ? next : -1;
    }

    /** The full capture sampled every cell in this interval on the owning thread. */
    void capturedRange(int first, int count) {
        pending.clear(first, first + count);
        deferred.clear(first, first + count);
    }

    void beginFinalDrain() {
        pending.or(deferred);
        deferred.clear();
    }

    List<Cell> drain(int maximum) {
        if (maximum <= 0) throw new IllegalArgumentException("recapture budget must be positive");
        List<Cell> drained = new ArrayList<>(maximum);
        while (drained.size() < maximum && !pending.isEmpty()) {
            int index = pending.nextSetBit(cursor);
            if (index < 0) index = pending.nextSetBit(0);
            pending.clear(index);
            // A new edit can make a parked cell runnable before the next full capture.
            deferred.clear(index);
            drained.add(new Cell(index % columns, index / columns));
            cursor = index + 1;
        }
        return drained;
    }

    boolean hasPending() {
        return !pending.isEmpty();
    }
}
