package dev.ringworld.world;

import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/** Scopes periodic graph propagation to one periodic chunk-manager update. */
public final class RingChunkLevelContext {
    private static final ThreadLocal<RingGeometry> ACTIVE = new ThreadLocal<>();

    private RingChunkLevelContext() { }

    public static boolean run(@Nullable RingGeometry geometry, BooleanSupplier operation) {
        RingGeometry previous = ACTIVE.get();
        ACTIVE.set(geometry);
        try {
            return operation.getAsBoolean();
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    @Nullable
    public static RingGeometry activeGeometry() {
        return ACTIVE.get();
    }

    /**
     * Ticket withdrawal can recompute neighbours outside runAllUpdates, including
     * during shutdown. A tracker belongs to one dimension for its lifetime.
     * Remember its first propagation scope, including a non-periodic one.
     */
    public static final class Tracker {
        private boolean bound;
        @Nullable private RingGeometry owner;

        public void onPropagation() {
            if (!bound) {
                owner = activeGeometry();
                bound = true;
            }
        }

        @Nullable
        public RingGeometry geometry() {
            return bound ? owner : activeGeometry();
        }
    }
}
