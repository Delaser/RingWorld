package dev.ringworld.server;

import dev.ringworld.world.AtlasPregenerationState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasPregenerationSchedulingPolicyTest {
    @Test
    void onlyRunningHandleMayScheduleChunks() {
        assertTrue(RingAtlasPregenerationSchedulingPolicy.maySchedule(AtlasPregenerationState.RUNNING));
        assertFalse(RingAtlasPregenerationSchedulingPolicy.maySchedule(AtlasPregenerationState.IDLE));
        assertFalse(RingAtlasPregenerationSchedulingPolicy.maySchedule(AtlasPregenerationState.PAUSED));
        assertFalse(RingAtlasPregenerationSchedulingPolicy.maySchedule(AtlasPregenerationState.SAVING));
        assertFalse(RingAtlasPregenerationSchedulingPolicy.maySchedule(AtlasPregenerationState.CANCELLED));
    }

    @Test
    void storagePressureCannotObstructPauseCompletionOrTeardown() {
        for (var state : AtlasPregenerationState.values()) {
            assertFalse(RingAtlasPregenerationSchedulingPolicy.mayHoldForStorage(state, true, false));
            assertFalse(RingAtlasPregenerationSchedulingPolicy.mayHoldForStorage(state, false, true));
            if (state != AtlasPregenerationState.RUNNING) {
                assertFalse(RingAtlasPregenerationSchedulingPolicy.mayHoldForStorage(state, false, false));
            }
        }
        assertTrue(RingAtlasPregenerationSchedulingPolicy.mayHoldForStorage(AtlasPregenerationState.RUNNING, false, false));
    }
}
