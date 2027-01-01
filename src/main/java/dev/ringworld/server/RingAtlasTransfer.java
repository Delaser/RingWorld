package dev.ringworld.server;

import dev.ringworld.net.RingAtlasBatchPayload;
import dev.ringworld.net.RingAtlasBatchReceipt;
import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingAtlasBatch;
import dev.ringworld.world.RingTerrainAtlas;

import java.util.ArrayDeque;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Bounded, ordered cold stream. Only immutable row snapshots go to the workers.
 * A position leaves the initial bitset at capture, so any later edit is
 * queued behind that capture, even if a later deflate finishes first. */
final class RingAtlasTransfer {
    enum Status { BUSY, ORDINARY, FINISHED, FALLBACK }
    static final int WINDOW = 12;
    static final int BURST = 4;
    static final int STALL_TICKS = 200;
    // Once a client has acknowledged a batch, give a short network pause a
    // chance to clear. The same byte and window bounds apply while waiting.
    static final int ACTIVE_STALL_TICKS = 400;
    static final int FLIGHT_BYTES = 192 * 1024;
    private static final int BURST_BYTES = 128 * 1024;
    private static final AtomicInteger SERIAL = new AtomicInteger();
    private static final Semaphore SLOTS = new Semaphore(24);
    private static final Executor COMPRESS = Executors.newFixedThreadPool(2, job -> {
        Thread thread = new Thread(job, "RingWorld Atlas batch compressor");
        thread.setDaemon(true);
        return thread;
    });

    private final long hash;
    private final int id = SERIAL.incrementAndGet();
    private final ArrayDeque<CompletableFuture<byte[]>> ready = new ArrayDeque<>();
    private final ArrayDeque<Integer> outstanding = new ArrayDeque<>();
    // One entry per sent or prepared batch, in wire order. Retain at most
    // WINDOW * CAPACITY coordinates, never the pinned pages or encoded bytes.
    private final ArrayDeque<TileCoordinate[]> pending = new ArrayDeque<>();
    private boolean draining;
    private int sent, received, bytesInFlight, idle;
    private boolean failed;
    private long wireBytes;
    private long maxCaptureNs;
    private final long started = System.nanoTime();

    RingAtlasTransfer(long hash) { this.hash = hash; }

    void receipt(RingAtlasBatchReceipt receipt) {
        if (receipt.stream() != id || receipt.worldHash() != hash || receipt.sequence() != received
                || outstanding.isEmpty()) return;
        if (!receipt.accepted()) { failed = true; return; }
        bytesInFlight -= outstanding.removeFirst();
        if (!draining) pending.removeFirst();
        received++;
        idle = 0;
    }

    int sent() { return sent; }
    long wireBytes() { return wireBytes; }
    long elapsedMs() { return (System.nanoTime() - started) / 1_000_000; }
    long maxCaptureMicros() { return maxCaptureNs / 1_000; }

    Status tick(RingTerrainAtlas atlas, RingTerrainAtlasServer.ClientStream stream,
                Consumer<RingAtlasBatchPayload> send, int burst) {
        return tick(atlas, stream, send, burst, COMPRESS);
    }

    Status tick(RingTerrainAtlas atlas, RingTerrainAtlasServer.ClientStream stream,
                Consumer<RingAtlasBatchPayload> send, int burst, Executor worker) {
        if (failed || hash != atlas.worldHash() || !atlas.isComplete()) return Status.FALLBACK;
        if (draining) {
            // Ordinary delivery can finish on its own. Never open a second
            // batch window while the client is still applying the first.
            if (!stream.hasInitial()) return Status.FINISHED;
            if (!outstanding.isEmpty()) return Status.ORDINARY;
            draining = false;
        }
        boolean active = received > 0 && !outstanding.isEmpty();
        if (++idle > (active ? ACTIVE_STALL_TICKS : STALL_TICKS)) {
            if (!active) return Status.FALLBACK;
            // Keep acknowledged tiles. Re-read all uncertain positions live,
            // including edits captured by jobs that have not finished. Late
            // compressor completions must never overwrite that newer data.
            for (var batch : pending) {
                for (var tile : batch) {
                    if (tile == null) break;
                    stream.queueChange(tile);
                }
            }
            pending.clear();
            ready.clear();
            draining = true;
            return Status.ORDINARY;
        }
        int bytes = 0;
        for (int i = 0; i < burst && !ready.isEmpty(); i++) {
            var next = ready.getFirst();
            if (!next.isDone()) break;
            if (next.isCompletedExceptionally()) return Status.FALLBACK;
            byte[] data = next.join();
            if ((bytes > 0 && bytes + data.length > BURST_BYTES)
                    || (bytesInFlight > 0 && bytesInFlight + data.length > FLIGHT_BYTES)) break;
            ready.removeFirst();
            bytes += data.length;
            wireBytes += data.length;
            bytesInFlight += data.length;
            outstanding.addLast(data.length);
            send.accept(new RingAtlasBatchPayload(hash, id, sent++, data));
        }
        if (!stream.hasInitial()) {
            return ready.isEmpty() && outstanding.isEmpty() ? Status.FINISHED : Status.BUSY;
        }
        long begin = System.nanoTime();
        int changes = 0;
        for (int n = 0; n < burst && stream.hasInitial()
                && outstanding.size() + ready.size() < WINDOW; n++) {
            if (bytesInFlight >= FLIGHT_BYTES || !SLOTS.tryAcquire()) break;
            boolean submitted = false;
            try {
                var block = new RingAtlasBatch.Writer();
                var positions = new TileCoordinate[RingAtlasBatch.CAPACITY];
                while (block.size() < RingAtlasBatch.CAPACITY && stream.hasInitial()) {
                    boolean normal = changes < RingTerrainAtlasServer.STREAM_TILES_PER_TICK;
                    var tile = normal ? stream.nextTile() : stream.nextInitial();
                    if (stream.tookChange()) changes++;
                    positions[block.size()] = tile;
                    block.add(atlas, tile.x(), tile.z());
                }
                ready.addLast(CompletableFuture.supplyAsync(() -> {
                    try { return block.compress(); }
                    finally { SLOTS.release(); }
                }, worker));
                submitted = true;
                pending.addLast(positions);
            } catch (RejectedExecutionException unavailable) {
                return Status.FALLBACK;
            } finally {
                if (!submitted) SLOTS.release();
            }
            if (System.nanoTime() - begin >= 1_500_000L) break;
        }
        maxCaptureNs = Math.max(maxCaptureNs, System.nanoTime() - begin);
        return Status.BUSY;
    }
}
