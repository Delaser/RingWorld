package dev.ringworld.world;

import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/** Scopes periodic graph propagation to one periodic chunk-manager update. */
public final class RingChunkLevelContext {
    private static final ThreadLocal<RingGeometry> ACTIVE = new ThreadLocal<>();

    private static final ThreadLocal<net.minecraft.server.level.ServerLevel> LEVEL = new ThreadLocal<>();

    public static boolean run(net.minecraft.server.level.ServerLevel level, RingGeometry geometry, BooleanSupplier operation) {
        var previous = LEVEL.get();
        LEVEL.set(level);
        try {
            return run(geometry, operation);
        } finally {
            if (previous == null) LEVEL.remove();
            else LEVEL.set(previous);
        }
    }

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
     * world's update). A weak level reference allows ownership checks without keeping a world alive.
     */
    public static final class Tracker {
        private boolean bound;
        private java.lang.ref.WeakReference<net.minecraft.server.level.ServerLevel> level;

        public boolean owned(int x, int z) {
            var ring = geometry();
            return ring != null && ExternalChunkSpace.reservedForScheduling(bound ? level.get() : LEVEL.get(), ring, x, z);
        }
        @Nullable private RingGeometry owner;

        public void onPropagation() {
            if (!bound) {
                owner = activeGeometry();
                level = new java.lang.ref.WeakReference<>(LEVEL.get());
                bound = true;
            }
        }

        @Nullable
        public RingGeometry geometry() {
            return bound ? owner : activeGeometry();
        }
    }
}
