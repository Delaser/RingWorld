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

    @Test void onlyTwoPackedGroupsCanBeResidentAndUploadsKeepTheirOrder() {
        var ids = List.of(1, 2, 3, 4, 5, 6, 7, 8, 9);
        var series = worker.new Groups<>(ids, 4, part -> {
            events.add("pack " + part.get(0));
            return part;
        }, part -> events.add("free " + part.get(0)));
        assertNull(series.ready());
        assertThrows(IllegalStateException.class, series::consumed);
        drain();
        assertEquals(List.of("pack 1", "pack 5"), events);
        assertEquals(ids.subList(0, 4), series.ready());
        assertSame(series.ready(), series.ready());
        assertFalse(series.consumed());
        assertEquals(ids.subList(4, 8), series.ready());
        assertFalse(series.consumed());
        assertNull(series.ready());
        drain();
        assertEquals(List.of(9), series.ready());
        assertTrue(series.consumed());
        drain();
        assertEquals(List.of("pack 1", "pack 5", "free 1", "pack 9", "free 5", "free 9"), events);
    }

    @Test void disconnectFreesReadyAndInProgressGroupsBeforeTheNextWindow() {
        var series = worker.new Groups<>(List.of("A", "B", "C"), 1, part -> {
            events.add("pack " + part.get(0));
            return part.get(0);
        }, part -> events.add("free " + part));
        tasks.remove().run();
        assertEquals("A", series.ready());
        series.cancel();
        series.cancel();
        worker.execute(() -> events.add("next window"));
        drain();
        assertEquals(List.of("pack A", "pack B", "free A", "free B", "next window"), events);
    }

    @Test void failedGroupDoesNotPreventTheFollowingGroupFromBeingReleased() {
        var series = worker.new Groups<>(List.of(1, 2, 3), 1, part -> {
            if (part.get(0) == 1) throw new IllegalStateException("pack failed");
            return part.get(0);
        }, part -> events.add("free " + part));
        drain();
        assertThrows(java.util.concurrent.CompletionException.class, series::ready);
        assertThrows(IllegalStateException.class, series::consumed);
        series.cancel();
        drain();
        assertEquals(List.of("free 2"), events);
    }
}
