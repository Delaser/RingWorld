package dev.ringworld.client.render;

import dev.ringworld.RingWorldMod;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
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

    /** Render-owner cursor. Allow one group to upload while the next packs.
     * Release each finished group on this FIFO before submitting a replacement. */
    final class Groups<I, O> {
        private final List<I> inputs;
        private final int size;
        private final Function<List<I>, O> pack;
        private final Consumer<O> dispose;
        private final ArrayDeque<CompletableFuture<O>> pending = new ArrayDeque<>(2);
        private int offset;

        Groups(List<I> inputs, int size, Function<List<I>, O> pack, Consumer<O> dispose) {
            if (size <= 0 || inputs.isEmpty()) throw new IllegalArgumentException("empty surface group");
            this.inputs = List.copyOf(inputs);
            this.size = size;
            this.pack = pack;
            this.dispose = dispose;
            enqueue();
            enqueue();
        }

        private void enqueue() {
            if (offset >= inputs.size()) return;
            int end = Math.min(inputs.size(), offset + size);
            var part = inputs.subList(offset, end);
            pending.addLast(CompletableFuture.supplyAsync(() -> pack.apply(part), RingSurfaceWorker.this));
            offset = end;
        }

        O ready() {
            var next = pending.getFirst();
            return next.isDone() ? next.join() : null;
        }

        boolean consumed() {
            var next = pending.getFirst();
            if (!next.isDone() || next.isCompletedExceptionally()) {
                throw new IllegalStateException("surface group has no completed result");
            }
            O batch = next.join();
            pending.removeFirst();
            release(() -> dispose.accept(batch));
            enqueue();
            return pending.isEmpty();
        }

        void cancel() {
            while (!pending.isEmpty()) abandon(pending.removeFirst(), dispose);
        }
    }
}
