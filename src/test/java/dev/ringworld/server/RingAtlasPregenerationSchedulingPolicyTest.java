package dev.ringworld.server;

import dev.ringworld.world.AtlasPregenerationState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.util.thread.TaskScheduler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasPregenerationSchedulingPolicyTest {
    @Test
    void workerControlsRunOnOwnerAndAreDiscardedWhenShutdownOvertakesDelivery() throws Exception {
        var running = new AtomicBoolean(true);
        var tasks = new ArrayDeque<Runnable>();
        var owner = TaskScheduler.wrapExecutor("test", tasks::add);
        var seen = new ArrayList<Thread>();
        Runnable send = () -> RingAtlasPregenerationService.enqueueWhileRunning(
                owner, running::get, () -> seen.add(Thread.currentThread()));
        var worker = new Thread(() -> {
            send.run();
            send.run();
        });
        worker.start();
        worker.join();
        assertTrue(seen.isEmpty());
        assertEquals(2, tasks.size());
        tasks.remove().run();
        running.set(false);
        tasks.remove().run();
        send.run();
        assertTrue(tasks.isEmpty());
        assertEquals(List.of(Thread.currentThread()), seen);
    }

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
