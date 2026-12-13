package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import java.util.Arrays;

/** Bounded, allocation-free sampling during opted-in visual tests. */
public final class RingFrameTimes {
    private final long[] intervals = new long[16384];
    private int count;
    private long previous;

    public void frame() {
        long now = System.nanoTime();
        if (previous != 0 && count < intervals.length) intervals[count++] = now - previous;
        previous = now;
    }

    public void report() {
        if (count == 0) return;
        Arrays.sort(intervals, 0, count);
        int slow = 0;
        for (int i = 0; i < count; ++i) if (intervals[i] > 50_000_000L) slow++;
        RingWorldMod.LOGGER.info("[ring-frames] frames={} medianMs={} p95Ms={} p99Ms={} maxMs={} over50={} saturated={}",
                count, ms(50), ms(95), ms(99), ms(100), slow, count == intervals.length);
    }

    private double ms(int percentile) {
        return intervals[(count * percentile + 99) / 100 - 1] / 1e6;
    }
}
