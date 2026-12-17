package dev.ringworld.server;

/** Shared player-load/ready-chunk capture ceiling; a single chunk is never split across ticks. */
final class RingAtlasCaptureBudget {
    static final int MAX_CHUNKS = 4;
    static final long NANOS = 2_000_000;

    // Leave room for another task and the next tick even if a chunk exceeds the soft budget.
    static final long IDLE_RESERVE = 4_000_000L;

    private int tick;
    private int captured;
    private long spent;
    private boolean available;
    private boolean servicing;

    void afterTickCapture(int tick, int captured, long elapsedNanos) {
        this.tick = tick;
        this.captured = captured;
        this.spent = elapsedNanos;
        available = true;
    }

    /** Continue the same allowance at the outer server wait, never grant a second first chunk. */
    boolean enterIdle(int tick, int limit, long remainingNanos) {
        if (!available || servicing || this.tick != tick || remainingNanos < IDLE_RESERVE + NANOS
                || spent >= NANOS || !allows(captured, limit, spent)) return false;
        servicing = true;
        return true;
    }

    int captured() { return captured; }
    long spent() { return spent; }

    void leaveIdle(int captured, long cost) {
        this.captured = captured;
        spent += cost;
        servicing = false;
    }

    static boolean allows(int captured, int requestLimit, long elapsedNanos) {
        return captured < Math.min(MAX_CHUNKS, requestLimit)
                && (captured == 0 || elapsedNanos < NANOS);
    }
}
