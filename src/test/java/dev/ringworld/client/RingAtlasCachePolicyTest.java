package dev.ringworld.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasCachePolicyTest {
    private final RingAtlasCachePolicy policy = new RingAtlasCachePolicy();

    @Test
    void aFullDownloadWritesOnceAfterTheOrderedCommitEvenAtRevisionZero() {
        policy.reset(true);
        assertTrue(policy.waitingForCommit());
        for (int tick = 0; tick < 2048; tick++) {
            policy.markDirty();
            long now = 100_000L + tick * 50L;
            assertFalse(policy.due(false, false, now, now));
            assertFalse(policy.due(true, false, now, now));
        }
        // The last tile publishes the image. Only the revision makes it reusable.
        assertFalse(policy.due(true, true, 202_400L, 202_400L));
        policy.committed();
        assertTrue(policy.due(true, true, 202_400L, 202_400L));
        policy.submitted(202_400L);
        assertFalse(policy.due(true, true, 202_500L, 202_400L));
        assertTrue(policy.idle());
    }

    @Test
    void anIncompleteServerStillCheckpointsProgressAndFlushesOnDisconnect() {
        policy.reset(false);
        policy.markDirty();
        assertTrue(policy.due(false, false, 20_000L, 20_000L));
        policy.submitted(20_000L);
        policy.markDirty();
        assertFalse(policy.due(false, false, 29_999L, 29_999L));
        assertTrue(policy.due(true, false, 29_999L, 29_999L));
        assertTrue(policy.due(false, false, 30_000L, 30_000L));
    }

    @Test
    void aWarmCacheRetainsQuietTimeRetryAndSessionReset() {
        policy.reset(false);
        policy.markDirty();
        policy.committed();
        assertFalse(policy.due(false, true, 59_999L, 50_000L));
        assertTrue(policy.due(false, true, 60_000L, 50_000L));
        policy.submitted(60_000L);
        policy.markDirty(); // writer failed
        assertTrue(policy.due(true, true, 60_001L, 50_000L));
        assertTrue(policy.due(false, true, 70_000L, 50_000L));
        policy.reset(true);
        policy.markDirty();
        policy.reset(false);
        assertTrue(policy.idle());
        assertFalse(policy.due(true, true, 90_000L, 0L));
    }
}
