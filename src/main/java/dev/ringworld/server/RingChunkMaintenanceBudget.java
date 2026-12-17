package dev.ringworld.server;

/** Cleanup must catch up before deferred holders turn a short hitch into heap exhaustion. */
public record RingChunkMaintenanceBudget(int tasks, int saves, long nanos) {
    public interface WritePressure {
        int ringworld$activeWrites();
        long ringworld$unloadPressure();
    }

    /** Vanilla's eager save limit, also used to bound ordinary cleanup. */
    public static boolean acceptsWork(int activeWrites) { return activeWrites < 128; }

    /**
     * Each pending holder may need a write, but many stale callbacks can
     * reference the same holder or no live holder. Bound both signals without
     * billing every callback as a separate save. Only prefetch uses this score.
     */
    public static long unloadPressure(int drops, int holders, int callbacks) {
        return (long) drops + Math.max(holders, callbacks / 8);
    }

    /**
     * A brief burst of writes alone is normal. Let disk catch up before the
     * queued unload work turns an explicit save into a long synchronous wait.
     * Counts are pressure signals, not a count of distinct unsaved chunks.
     */
    public static boolean canPregenerate(int activeWrites, long backlog) {
        return activeWrites < 96 || backlog < 384;
    }

    private static final RingChunkMaintenanceBudget NORMAL = new RingChunkMaintenanceBudget(256, 16, 2_000_000L);
    private static final RingChunkMaintenanceBudget CATCH_UP = new RingChunkMaintenanceBudget(4096, 64, 8_000_000L);
    private static final RingChunkMaintenanceBudget PRESSURE = new RingChunkMaintenanceBudget(16384, 128, 20_000_000L);

    public static RingChunkMaintenanceBudget select(long backlog, long usedHeap, long maxHeap) {
        if (backlog >= 8192 || (maxHeap > 0 && usedHeap >= maxHeap - maxHeap / 10)) return PRESSURE;
        if (backlog > 2000 || (maxHeap > 0 && usedHeap >= maxHeap - maxHeap / 5)) return CATCH_UP;
        return NORMAL;
    }
}
