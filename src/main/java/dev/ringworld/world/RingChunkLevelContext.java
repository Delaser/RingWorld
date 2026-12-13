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
     * A chunk tracker lives for one dimension. Ticket removal may recompute a
     * neighbour synchronously outside the manager update (or inside another
     * world's update). Retain only the immutable geometry, never a world.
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
