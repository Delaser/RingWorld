package dev.ringworld.server;

import dev.ringworld.world.RingAtlasSurfaceInvalidation.Cell;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntConsumer;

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

    /** Only the four touching columns can gain or lose an exposed Atlas side face. */
    void enqueueSideNeighbours(Cell cell, int rows) {
        enqueue(new Cell(Math.floorMod(cell.column() - 1, columns), cell.row()));
        enqueue(new Cell((cell.column() + 1) % columns, cell.row()));
        if (cell.row() > 0) enqueue(new Cell(cell.column(), cell.row() - 1));
        if (cell.row() + 1 < rows) enqueue(new Cell(cell.column(), cell.row() + 1));
    }

    void defer(Cell cell) {
        deferred.set(cell.row() * columns + cell.column());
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

    /** Capture work owned by a saving chunk. A failed sample remains queued. */
    void captureOutstandingRange(int first, int count, IntConsumer capture) {
        for (int index = first; index < first + count; index++) {
            if (pending.get(index) || deferred.get(index)) {
                capture.accept(index);
                capturedRange(index, 1);
            }
        }
    }

    boolean hasOutstanding() {
        return !pending.isEmpty() || !deferred.isEmpty();
    }

    boolean hasPending() {
        return !pending.isEmpty();
    }
}
