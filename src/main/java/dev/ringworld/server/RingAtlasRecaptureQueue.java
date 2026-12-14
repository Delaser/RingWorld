package dev.ringworld.server;

import dev.ringworld.world.RingAtlasSurfaceInvalidation.Cell;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntConsumer;

/** Exact Atlas-cell work bounded by the dimensions of the world-owned Atlas. */
final class RingAtlasRecaptureQueue {
    private final int columns;
    private final Cells pending = new Cells();
    private final Cells deferred = new Cells();
    private int cursor;

    RingAtlasRecaptureQueue(int columns) {
        this.columns = columns;
    }

    void enqueue(Cell cell) {
        pending.set(cell.row() * columns + cell.column());
    }

    /** Only the four touching columns can gain or lose an exposed Atlas side face. */
    void enqueueSideNeighbours(Cell cell, int rows) {
        int index = cell.row() * columns + cell.column();
        pending.set(cell.column() == 0 ? index + columns - 1 : index - 1);
        pending.set(cell.column() + 1 == columns ? index - columns + 1 : index + 1);
        if (cell.row() > 0) pending.set(index - columns);
        if (cell.row() + 1 < rows) pending.set(index + columns);
    }

    /** A successful sample already read all four adjacent heights from this chunk.
     * On its boundary a neighbour's stored height can still be awaiting a direct edit. */
    void capturedInteriorSides(Cell cell, int localX, int localZ, int step) {
        if (localX < step || localZ < step || localX + step >= 16 || localZ + step >= 16) return;
        pending.clear(cell.row() * columns + cell.column());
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
        pending.absorb(deferred);
    }

    List<Cell> drain(int maximum) {
        if (maximum <= 0) throw new IllegalArgumentException("recapture budget must be positive");
        if (pending.isEmpty()) return List.of();
        List<Cell> drained = new ArrayList<>(maximum);
        while (drained.size() < maximum && !pending.isEmpty()) {
            cursor = pending.drainPage(cursor, columns, maximum, drained, deferred);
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

    /** A single edit near the far rim must not scan every empty word back
     * to row zero. A page covers 65,536 cells. Only touched pages
     * allocate storage. Empty pages can be reused by later edits. */
    private static final class Cells {
        private static final int SHIFT = 16;
        private static final int SIZE = 1 << SHIFT;
        private static final int MASK = SIZE - 1;
        private final BitSet active = new BitSet();
        private BitSet[] pages = new BitSet[0];

        boolean isEmpty() { return active.isEmpty(); }

        private BitSet activate(int index) {
            if (index >= pages.length) {
                pages = java.util.Arrays.copyOf(pages, Math.max(pages.length * 2, index + 1));
            }
            if (pages[index] == null) pages[index] = new BitSet(SIZE);
            if (pages[index].isEmpty()) active.set(index);
            return pages[index];
        }

        void set(int index) { activate(index >>> SHIFT).set(index & MASK); }

        boolean get(int index) {
            int p = index >>> SHIFT;
            return active.get(p) && pages[p].get(index & MASK);
        }

        void clear(int index) {
            int p = index >>> SHIFT;
            if (!active.get(p)) return;
            pages[p].clear(index & MASK);
            if (pages[p].isEmpty()) active.clear(p);
        }

        void clear(int first, int end) {
            if (first == end || active.isEmpty()) return;
            for (int p = first >>> SHIFT; p <= ((end - 1) >>> SHIFT); p++) {
                if (!active.get(p)) continue;
                int start = p << SHIFT;
                pages[p].clear(Math.max(0, first - start), Math.min(SIZE, end - start));
                if (pages[p].isEmpty()) active.clear(p);
            }
        }

        /** Iterate consecutive work within one page before clearing it. The
         * returned cursor always follows the last consumed cell, or wraps. */
        int drainPage(int from, int columns, int maximum, List<Cell> drained, Cells deferred) {
            int p = active.nextSetBit(from >>> SHIFT);
            if (p < 0) return 0;
            BitSet page = pages[p];
            int first = page.nextSetBit(p == (from >>> SHIFT) ? from & MASK : 0);
            if (first < 0) return (p + 1) << SHIFT;
            int base = p << SHIFT;
            int end = first;
            boolean parked = deferred.active.get(p);
            for (int bit = first; bit >= 0; bit = page.nextSetBit(end)) {
                int index = base + bit;
                // A new edit makes this exact cell runnable. Do not remove
                // other parked cells in the gaps between pending samples.
                if (parked) deferred.clear(index);
                drained.add(new Cell(index % columns, index / columns));
                end = bit + 1;
                if (drained.size() == maximum) break;
            }
            page.clear(first, end);
            if (page.isEmpty()) active.clear(p);
            return base + end;
        }

        void absorb(Cells other) {
            for (int p = other.active.nextSetBit(0); p >= 0; p = other.active.nextSetBit(p + 1)) {
                activate(p).or(other.pages[p]);
                other.pages[p].clear();
            }
            other.active.clear();
        }
    }
}
