package dev.ringworld.server;

import dev.ringworld.world.RingAtlasSurfaceInvalidation.Cell;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasRecaptureQueueTest {
    @Test
    void sideRefreshWrapsTheSeamAndStopsAtTheRim() {
        var queue = new RingAtlasRecaptureQueue(16);
        queue.enqueueSideNeighbours(new Cell(0, 0), 8);
        assertEquals(Set.of(new Cell(15, 0), new Cell(1, 0), new Cell(0, 1)),
                Set.copyOf(queue.drain(16)));
        queue.enqueueSideNeighbours(new Cell(15, 7), 8);
        assertEquals(Set.of(new Cell(14, 7), new Cell(0, 7), new Cell(15, 6)),
                Set.copyOf(queue.drain(16)));
    }

    @Test
    void interiorSamplesRetireOnlyTheSidePassOfSuccessfullyCapturedCells() {
        var queue = new RingAtlasRecaptureQueue(256);
        for (int z = 16; z < 80; z++) for (int x = 16; x < 112; x++)
            queue.enqueueSideNeighbours(new Cell(x, z), 128);
        Cell unavailable = new Cell(20, 20);
        for (int z = 16; z < 80; z++) for (int x = 16; x < 112; x++) {
            Cell cell = new Cell(x, z);
            if (!cell.equals(unavailable)) queue.capturedInteriorSides(cell, x & 15, z & 15, 1);
        }
        var pending = Set.copyOf(queue.drain(8192));
        // A 96x64 edit plus its outside edge. Each 16x16 chunk can retire 14x14.
        assertEquals(6144 + 320 - 24 * 196 + 1, pending.size());
        assertTrue(pending.contains(unavailable));
        assertTrue(pending.contains(new Cell(15, 20)));
        assertTrue(pending.contains(new Cell(31, 20)));
        assertTrue(pending.contains(new Cell(32, 20)));
        assertFalse(pending.contains(new Cell(33, 20)));
        queue.enqueueSideNeighbours(new Cell(32, 20), 128);
        assertTrue(queue.drain(4).contains(new Cell(33, 20)));
    }

    @Test
    void sideCoverageUsesActualChunkOffsetsAtEverySamplingStep() {
        for (int step : new int[]{1, 2, 4, 8, 16}) {
            var queue = new RingAtlasRecaptureQueue(8192);
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                Cell cell = new Cell(x, 512 + z);
                queue.enqueue(cell);
                queue.capturedInteriorSides(cell, x, z, step);
                boolean boundary = Math.floorDiv(x - step, 16) != 0 || Math.floorDiv(z - step, 16) != 0
                        || Math.floorDiv(x + step, 16) != 0 || Math.floorDiv(z + step, 16) != 0;
                assertEquals(boundary ? List.of(cell) : List.of(), queue.drain(1));
            }
        }
    }

    @Test
    void duplicatesAndBatchesDoNotLoseEdits() {
        var queue = new RingAtlasRecaptureQueue(32);
        var first = new Cell(2, 3);
        var second = new Cell(4, 5);
        queue.enqueue(first);
        queue.enqueue(first);
        queue.enqueue(second);
        assertEquals(List.of(first), queue.drain(1));
        assertEquals(List.of(second), queue.drain(1));
        assertFalse(queue.hasPending());
    }

    @Test
    void repeatedLowIndexEditCannotStarveOtherWork() {
        var queue = new RingAtlasRecaptureQueue(8192);
        var low = new Cell(0, 0);
        var distant = new Cell(8000, 0);
        queue.enqueue(distant);
        queue.enqueue(low);
        assertEquals(List.of(low), queue.drain(1));
        queue.enqueue(low);
        assertEquals(List.of(distant), queue.drain(1));
        assertEquals(List.of(low), queue.drain(1));
    }

    @Test
    void bulkEditsNeverScheduleUntouchedCells() {
        var queue = new RingAtlasRecaptureQueue(8192);
        Set<Cell> expected = new HashSet<>();
        for (int i = 0; i < 6144; i++) {
            var cell = new Cell(i, 2);
            expected.add(cell);
            queue.enqueue(cell);
        }
        while (queue.hasPending()) {
            var batch = queue.drain(64);
            assertTrue(batch.size() <= 64);
            for (Cell cell : batch) assertTrue(expected.remove(cell), cell.toString());
        }
        assertTrue(expected.isEmpty());
    }

    @Test
    void fullCaptureAcknowledgesQueuedAndDeferredWorkAcrossChunkBoundaries() {
        var queue = new RingAtlasRecaptureQueue(32);
        var queued = new Cell(0, 1);
        var parked = new Cell(15, 1);
        var neighbour = new Cell(16, 1);
        var previousRow = new Cell(31, 0);
        queue.enqueue(queued);
        queue.defer(parked);
        queue.defer(neighbour);
        queue.enqueue(previousRow);
        queue.capturedRange(32, 16);
        assertEquals(List.of(previousRow), queue.drain(64));
        assertFalse(queue.hasPending());
        queue.beginFinalDrain();
        assertEquals(List.of(neighbour), queue.drain(64));
        assertFalse(queue.hasPending());
    }

    @Test
    void savingOwnerSeesBothPendingAndParkedEditsAndAcknowledgesOnlyItsCells() {
        var queue = new RingAtlasRecaptureQueue(32);
        var parked = new Cell(3, 5);
        var queued = new Cell(4, 5);
        var otherChunk = new Cell(19, 5);
        queue.defer(parked);
        queue.enqueue(queued);
        queue.defer(otherChunk);
        var captured = new ArrayList<Integer>();
        queue.captureOutstandingRange(160, 16, captured::add);
        assertEquals(List.of(163, 164), captured);
        assertTrue(queue.hasOutstanding());
        queue.beginFinalDrain();
        assertEquals(List.of(otherChunk), queue.drain(64));
        assertFalse(queue.hasOutstanding());
    }

    @Test
    void failedOwnerCapturePreservesTheCurrentAndRemainingCellsForRetry() {
        var queue = new RingAtlasRecaptureQueue(32);
        queue.defer(new Cell(1, 0));
        queue.enqueue(new Cell(2, 0));
        queue.defer(new Cell(3, 0));
        assertThrows(IllegalStateException.class, () ->
                queue.captureOutstandingRange(0, 16, index -> {
                    if (index == 2) throw new IllegalStateException("sampling failed");
                }));
        queue.beginFinalDrain();
        assertEquals(List.of(new Cell(2, 0), new Cell(3, 0)), queue.drain(64));
    }

    @Test
    void successfulRecaptureAfterAnotherEditCannotInvalidateCellAgainAtStop() {
        var queue = new RingAtlasRecaptureQueue(32);
        var cell = new Cell(3, 5);
        queue.defer(cell);
        queue.enqueue(cell);
        assertEquals(List.of(cell), queue.drain(1));
        queue.beginFinalDrain();
        assertFalse(queue.hasPending());
    }

    @Test
    void mixedSavesDeferralsAndWrapsFollowTheExactCellCursor() {
        int columns = 32768;
        int limit = columns * 512;
        var q = new RingAtlasRecaptureQueue(columns);
        var pending = new java.util.TreeSet<Integer>();
        var deferred = new java.util.TreeSet<Integer>();
        int cursor = 0;
        var random = new java.util.Random(481);
        for (int step = 0; step < 10000; step++) {
            // Exercise the first and last pages as well as ranges that straddle pages.
            int index = switch (step % 4) {
                case 0 -> 65528 + random.nextInt(16);
                case 1 -> limit - 16 + random.nextInt(16);
                case 2 -> random.nextInt(16);
                default -> random.nextInt(limit);
            };
            var cell = new Cell(index % columns, index / columns);
            switch (random.nextInt(10)) {
                case 0, 1, 2, 3 -> {
                    q.enqueue(cell);
                    pending.add(index);
                }
                case 4, 5 -> {
                    q.defer(cell);
                    deferred.add(index);
                }
                case 6 -> {
                    int end = Math.min(index + 16, limit);
                    q.capturedRange(index, end - index);
                    pending.subSet(index, end).clear();
                    deferred.subSet(index, end).clear();
                }
                case 7 -> {
                    int end = Math.min(index + 16, limit);
                    var expect = new java.util.TreeSet<>(pending.subSet(index, end));
                    expect.addAll(deferred.subSet(index, end));
                    var saved = new ArrayList<Integer>();
                    q.captureOutstandingRange(index, end - index, saved::add);
                    assertEquals(List.copyOf(expect), saved);
                    pending.removeAll(saved);
                    deferred.removeAll(saved);
                }
                case 8 -> {
                    q.beginFinalDrain();
                    pending.addAll(deferred);
                    deferred.clear();
                }
                default -> {
                    int maximum = 1 + random.nextInt(16);
                    var expected = new ArrayList<Cell>();
                    while (!pending.isEmpty() && expected.size() < maximum) {
                        var next = pending.ceiling(cursor);
                        if (next == null) next = pending.first();
                        expected.add(new Cell(next % columns, next / columns));
                        pending.remove(next);
                        deferred.remove(next);
                        cursor = next + 1;
                    }
                    assertEquals(expected, q.drain(maximum));
                }
            }
            assertEquals(!pending.isEmpty(), q.hasPending());
            assertEquals(!pending.isEmpty() || !deferred.isEmpty(), q.hasOutstanding());
        }
        q.beginFinalDrain();
        pending.addAll(deferred);
        var rest = new java.util.TreeSet<Integer>();
        while (q.hasPending()) {
            for (var cell : q.drain(64)) assertTrue(rest.add(cell.row() * columns + cell.column()));
        }
        assertEquals(pending, rest);
    }
}
