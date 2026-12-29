package dev.ringworld.client.render;

import dev.ringworld.RingWorldMod;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Builds and native releases share a single FIFO, even across a session change.
 * A new build cannot borrow the previous staging images or allocate its mesh
 * until the previous release has finished. GPU objects stay on the render thread.
 */
final class RingSurfaceWorker implements Executor {
    private final Executor queue;

    RingSurfaceWorker() {
        this(Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "RingWorld surface builder");
            thread.setDaemon(true);
            return thread;
        }));
    }

    RingSurfaceWorker(Executor queue) {
        this.queue = queue;
    }

    @Override public void execute(Runnable task) {
        queue.execute(task);
    }

    void release(Runnable action) {
        execute(() -> {
            long start = System.nanoTime();
            try {
                action.run();
            } catch (RuntimeException failure) {
                RingWorldMod.LOGGER.error("Could not release Atlas staging data", failure);
            }
            if (Boolean.getBoolean("ringworld.profileSurfaceBuilds")) {
                RingWorldMod.LOGGER.info("RingWorld surface release took {} ms",
                        (System.nanoTime() - start) / 1_000_000.0);
            }
        });
    }

    /** The build was submitted to this FIFO before the render thread abandoned it.
     * Reserve its release slot immediately, even if the build has not yet finished.
     * A completion callback can otherwise run on the caller or behind the next build. */
    <T> void abandon(CompletableFuture<T> build, Consumer<T> dispose) {
        release(() -> {
            if (build.isDone() && !build.isCompletedExceptionally()) dispose.accept(build.join());
        });
    }
}
