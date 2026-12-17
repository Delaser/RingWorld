package dev.ringworld.server;

import dev.ringworld.world.RingAtlasSurfaceInvalidation.Cell;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasRecaptureQueueTest {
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
    void savingOwnerAcknowledgesOnlySampledPendingAndDeferredCells() {
        var queue = new RingAtlasRecaptureQueue(64);
        queue.enqueue(new Cell(17, 1));
        queue.defer(new Cell(16, 1));
        queue.defer(new Cell(32, 1));
        assertEquals(-1, queue.nextWorkInRange(64, 80));
        assertEquals(80, queue.nextWorkInRange(80, 96));
        queue.capturedRange(80, 1);
        assertEquals(81, queue.nextWorkInRange(80, 96));
        queue.capturedRange(81, 1);
        assertEquals(-1, queue.nextWorkInRange(80, 96));
        assertEquals(96, queue.nextWorkInRange(96, 112));
    }
}
