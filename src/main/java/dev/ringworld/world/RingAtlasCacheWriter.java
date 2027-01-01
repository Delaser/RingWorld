package dev.ringworld.world;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Serialized, coalescing cache writes with caller-owned snapshot capture. */
public final class RingAtlasCacheWriter {
    private final Executor executor;
    private final LinkedHashMap<Path, Write> pending = new LinkedHashMap<>();
    private boolean draining;

    public RingAtlasCacheWriter() {
        this(new ThreadPoolExecutor(0, 1, 1, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), task -> {
                    Thread thread = new Thread(task, "RingWorld atlas cache writer");
                    // Finish queued final snapshots on normal JVM exit. Idle workers
                    // expire, so this does not keep an otherwise closed client alive.
                    thread.setDaemon(false);
                    return thread;
                }));
        Runtime.getRuntime().addShutdownHook(new Thread(this::awaitIdle,
                "RingWorld atlas cache final flush"));
    }

    RingAtlasCacheWriter(Executor executor) { this.executor = executor; }

    /** An interrupted grid is never a usable committed cache. One sibling per world. */
    public static Path partialPath(Path cache) {
        return cache.resolveSibling(cache.getFileName() + ".part");
    }

    private final java.util.Map<Path, CompletableFuture<Void>> partials = new java.util.HashMap<>();

    public synchronized CompletableFuture<Void> interrupted(Path cache, RingTerrainAtlas atlas) {
        if (atlas.isComplete()) throw new IllegalArgumentException("Expected a partial download");
        Path target = partialPath(cache.toAbsolutePath().normalize());
        var saved = submit(target, atlas);
        partials.put(target, saved);
        saved.whenComplete((done, error) -> {
            synchronized (this) { partials.remove(target, saved); }
        });
        return saved;
    }

    /** Only the cache reader waits, and only for this world's pending checkpoint. */
    public void awaitPartial(Path cache) {
        CompletableFuture<Void> pendingWrite;
        synchronized (this) {
            pendingWrite = partials.get(partialPath(cache.toAbsolutePath().normalize()));
        }
        if (pendingWrite != null) pendingWrite.handle((ignored, failure) -> null).join();
    }

    public CompletableFuture<Void> submit(Path path, RingTerrainAtlas atlas) {
        Path target = path.toAbsolutePath().normalize();
        RingTerrainAtlas snapshot = atlas.snapshot();
        synchronized (this) {
            // Preserve submission order between a cache and its partial sibling
            // even when a pending write is replaced.
            Write previous = pending.remove(target);
            CompletableFuture<Void> completion = previous == null
                    ? new CompletableFuture<>() : previous.completion();
            pending.put(target, new Write(snapshot, completion));
            if (!draining) {
                draining = true;
                executor.execute(this::drain);
            }
            return completion;
        }
    }

    private void drain() {
        while (true) {
            Path path;
            Write write;
            synchronized (this) {
                var iterator = pending.entrySet().iterator();
                if (!iterator.hasNext()) {
                    draining = false;
                    notifyAll();
                    return;
                }
                var entry = iterator.next();
                path = entry.getKey();
                write = entry.getValue();
                iterator.remove();
            }
            CacheSaveEvent event = new CacheSaveEvent();
            event.revision = write.snapshot().revision();
            event.cells = write.snapshot().cellCount();
            event.begin();
            try {
                write.snapshot().save(path);
                if (write.snapshot().isComplete()) {
                    try {
                        java.nio.file.Files.deleteIfExists(partialPath(path));
                    } catch (java.io.IOException ignored) {
                        // A stale candidate cannot override a complete hit.
                    }
                }
                event.success = true;
                write.completion().complete(null);
            } catch (Exception exception) {
                write.completion().completeExceptionally(exception);
            } finally {
                event.commit();
            }
        }
    }

    /** Only the JVM shutdown hook waits; render-thread teardown merely queues a snapshot. */
    private synchronized void awaitIdle() {
        boolean interrupted = false;
        while (draining) {
            try {
                wait();
            } catch (InterruptedException exception) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    private record Write(RingTerrainAtlas snapshot, CompletableFuture<Void> completion) {}

    @jdk.jfr.Name("ringworld.AtlasCacheSave")
    @jdk.jfr.Label("RingWorld Atlas cache save")
    private static final class CacheSaveEvent extends jdk.jfr.Event {
        long revision;
        int cells;
        boolean success;
    }
}
