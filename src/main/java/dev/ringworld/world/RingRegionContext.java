package dev.ringworld.world;

import java.util.function.Supplier;

/** Marks generation-region arrays created for each periodic dimension. */
public final class RingRegionContext {
    private static final ThreadLocal<Integer> CIRCUMFERENCE_CHUNKS = new ThreadLocal<>();

    private static final ThreadLocal<Integer> WIDTH = new ThreadLocal<>();
    public static int activeWidth() { return WIDTH.get() == null ? 0 : WIDTH.get(); }
    public static <T> T run(RingGeometry geometry, Supplier<T> operation) {
        Integer old = WIDTH.get();
        WIDTH.set(geometry.toroidal() ? geometry.widthChunks() : 0);
        try { return run(geometry.circumferenceChunks(), operation); }
        finally { if (old == null) WIDTH.remove(); else WIDTH.set(old); }
    }

    /** A nested storage region must never inherit its caller's periodic aliases. */
    public static <T> T unprojected(Supplier<T> operation) {
        if (activeCircumferenceChunks() == 0) return operation.get();
        Integer previousWidth = WIDTH.get();
        Integer previousLength = CIRCUMFERENCE_CHUNKS.get();
        WIDTH.remove();
        CIRCUMFERENCE_CHUNKS.remove();
        try {
            return operation.get();
        } finally {
            if (previousWidth != null) WIDTH.set(previousWidth);
            if (previousLength != null) CIRCUMFERENCE_CHUNKS.set(previousLength);
        }
    }

    private RingRegionContext() { }

    public static <T> T run(int circumferenceChunks, Supplier<T> operation) {
        Integer previous = CIRCUMFERENCE_CHUNKS.get();
        CIRCUMFERENCE_CHUNKS.set(circumferenceChunks);
        try {
            return operation.get();
        } finally {
            if (previous == null) CIRCUMFERENCE_CHUNKS.remove();
            else CIRCUMFERENCE_CHUNKS.set(previous);
        }
    }

    public static int activeCircumferenceChunks() {
        return CIRCUMFERENCE_CHUNKS.get() == null ? 0 : CIRCUMFERENCE_CHUNKS.get();
    }
}
