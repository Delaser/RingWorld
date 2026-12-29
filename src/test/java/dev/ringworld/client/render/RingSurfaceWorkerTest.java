package dev.ringworld.client.render;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfaceWorkerTest {
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private final RingSurfaceWorker worker = new RingSurfaceWorker(tasks::add);
    private final List<String> events = new ArrayList<>();

    private void drain() {
        while (!tasks.isEmpty()) tasks.remove().run();
    }

    @Test void finalUploadReturnsWithoutClosingNativeBytesAndNextBuildCanReuseThem() {
        worker.release(() -> events.add("recycle"));
        worker.execute(() -> events.add("next build"));
        assertTrue(events.isEmpty());
        drain();
        assertEquals(List.of("recycle", "next build"), events);
    }

    @Test void resultReadyBeforeDisconnectDoesNotCloseOnCaller() {
        var build = CompletableFuture.supplyAsync(() -> "native", worker);
        drain();
        assertTrue(build.isDone());
        worker.abandon(build, events::add);
        assertTrue(events.isEmpty());
        drain();
        assertEquals(List.of("native"), events);
    }

    @Test void unfinishedBuildReleasesBeforeDisposingOldSessionAndStartingAnother() {
        var build = CompletableFuture.supplyAsync(() -> {
            events.add("old build");
            return "old bytes";
        }, worker);
        worker.abandon(build, events::add);
        worker.release(() -> events.add("old staging"));
        worker.execute(() -> events.add("new build"));
        assertFalse(build.isDone());
        assertTrue(events.isEmpty());
        drain();
        assertEquals(List.of("old build", "old bytes", "old staging", "new build"), events);
    }

    @Test void failedOrCancelledBuildDoesNotDisposeTwiceOrBlockNextSession() {
        var failed = CompletableFuture.<String>supplyAsync(() -> {
            throw new IllegalStateException("already cleaned up by build");
        }, worker);
        var cancelled = new CompletableFuture<String>();
        cancelled.cancel(false);
        worker.abandon(failed, events::add);
        worker.abandon(cancelled, events::add);
        worker.execute(() -> events.add("new build"));
        drain();
        assertTrue(failed.isCompletedExceptionally());
        assertEquals(List.of("new build"), events);
    }
}
