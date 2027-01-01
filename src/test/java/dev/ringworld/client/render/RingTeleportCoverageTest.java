package dev.ringworld.client.render;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingTeleportCoverageTest {
    private static final long MS = 1_000_000L;
    private static final Vec3 EYE = new Vec3(184.5, 168.62, -78.5);

    private static RingTeleportCoverage arrival() {
        var c = new RingTeleportCoverage();
        c.beginFrame(EYE, MS);
        c.trackDistance(16, MS);
        c.check(MS, false);
        assertEquals(1f, c.fade(MS));
        return c;
    }

    @Test void queueThatEmptiesBetweenSubmissionsCanFinishTheOriginalFade() {
        var c = arrival();
        for (int i = 0; i < 4; i++) {
            long t = (1 + i * 100) * MS;
            c.recordIdle(true, t + 5 * MS);
            c.beginFrame(EYE, t + 100 * MS);
            // The new jobs submitted just before this poll are still queued.
            assertTrue(c.consumeIdle(t + 100 * MS));
            assertFalse(c.consumeIdle(t + 100 * MS));
            c.check(t + 100 * MS, true);
            assertEquals(1f - i * 100f / 350f, c.fade(t + 100 * MS), 0.00001f);
        }
        assertEquals(0f, c.fade(451 * MS));
        c.recordIdle(true, 452 * MS);
        assertFalse(c.consumeIdle(453 * MS));
    }

    @Test void missingChunksOrNoQueueCompletionHoldEvenAfterAnInterruptedFade() {
        var c = arrival();
        c.check(101 * MS, true);
        assertTrue(c.fade(151 * MS) < 1f);
        for (int i = 2; i < 202; i++) {
            long now = (i * 100L + 1) * MS;
            boolean empty = i < 102;
            boolean arrived = !empty;
            c.recordIdle(empty, now - 10 * MS);
            boolean drained = c.consumeIdle(now);
            assertEquals(empty, drained);
            c.check(now, drained && arrived);
            assertEquals(1f, c.fade(now));
        }
    }

    @Test void aProofCannotSurviveDistanceChangesChunkBoundariesOrWorldClear() {
        var c = arrival();
        c.recordIdle(true, 2 * MS);
        c.trackDistance(8, 3 * MS);
        assertFalse(c.consumeIdle(3 * MS));
        for (Vec3 point : new Vec3[]{new Vec3(192, 168, -78.5), new Vec3(192, 168, -80.25),
                new Vec3(192, 184, -80.25)}) {
            c.fade(4 * MS);
            c.recordIdle(true, 5 * MS);
            c.beginFrame(point, 6 * MS);
            assertFalse(c.consumeIdle(6 * MS));
        }
        c.fade(7 * MS);
        c.recordIdle(true, 8 * MS);
        c.clear();
        assertFalse(c.consumeIdle(9 * MS));
        c.beginFrame(EYE, 10 * MS);
        assertEquals(1f, c.fade(10 * MS));
    }

    @Test void crossingTheLastMillisecondOfTheFadeChecksTheNewFringeImmediately() {
        for (boolean complete : new boolean[]{false, true}) {
            var c = arrival();
            for (int i = 1; i <= 4; i++) c.check((i * 100L + 1) * MS, true);
            c.fade(401 * MS);
            c.recordIdle(true, 402 * MS);
            assertFalse(c.checkDue(450 * MS));
            c.beginFrame(new Vec3(192, EYE.y, EYE.z), 450 * MS);
            assertTrue(c.checkDue(450 * MS));
            assertFalse(c.consumeIdle(450 * MS));
            c.check(450 * MS, complete);
            assertEquals(complete ? 0f : 1f, c.fade(451 * MS));
        }
    }

    @Test void oldEndOfFrameSignalsExpireAndOnlyTheFirstObservationCounts() {
        var c = arrival();
        c.recordIdle(true, 2 * MS);
        c.recordIdle(true, 200 * MS);
        assertFalse(c.consumeIdle(202 * MS));
    }
}
