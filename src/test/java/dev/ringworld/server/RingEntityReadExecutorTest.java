package dev.ringworld.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.util.thread.ConsecutiveExecutor;
import net.minecraft.util.thread.TaskScheduler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingEntityReadExecutorTest {
    private static final class StoppingOwner implements Executor, TaskScheduler<Runnable> {
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        int inline;
        @Override public String name() { return "test"; }
        @Override public Runnable wrapRunnable(Runnable task) { return task; }
        @Override public void schedule(Runnable task) { queue.add(task); }
        @Override public void execute(Runnable task) { inline++; task.run(); }
    }

    @Test void ownerFlushCompletesAcceptedBatchesInOrderWithoutWaitingForAnotherTick() throws Exception {
        var server = new StoppingOwner();
        Thread owner = Thread.currentThread();
        var guarded = RingEntityReadExecutor.guard(server, server, () -> Thread.currentThread() == owner, () -> true);
        var reads = new ConsecutiveExecutor(guarded, "entity-deserializer");
        var seen = new ArrayList<Integer>();
        var pending = new ArrayList<CompletableFuture<Void>>();
        var worker = new Thread(() -> {
            for (int i = 0; i < 10; i++) {
                int id = i;
                pending.add(CompletableFuture.runAsync(() -> {
                    assertSame(owner, Thread.currentThread());
                    seen.add(id);
                }, reads::schedule));
            }
        });
        worker.start();
        worker.join();
        assertEquals(10, pending.size());
        assertEquals(0, server.inline);
        assertEquals(1, server.queue.size());
        assertTrue(seen.isEmpty());
        reads.runAll(); // EntityStorage.flush after the disk synchronisation
        assertTrue(pending.stream().allMatch(CompletableFuture::isDone));
        pending.forEach(CompletableFuture::join);
        server.queue.remove().run();
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), seen);
        assertTrue(server.queue.isEmpty());
    }

    @Test void ownerOtherDimensionsAndThirdPartyExecutorsKeepOriginalDispatch() {
        var server = new StoppingOwner();
        Executor other = Runnable::run;
        assertSame(other, RingEntityReadExecutor.guard(other, server, () -> false, () -> true));
        RingEntityReadExecutor.guard(server, server, () -> true, () -> true).execute(() -> {});
        RingEntityReadExecutor.guard(server, server, () -> false, () -> false).execute(() -> {});
        assertEquals(2, server.inline);
        assertTrue(server.queue.isEmpty());
    }
}
