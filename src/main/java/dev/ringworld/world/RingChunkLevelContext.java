package dev.ringworld.world;

import java.lang.ref.WeakReference;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/** Scopes periodic graph propagation to one periodic chunk-manager update. */
public final class RingChunkLevelContext {
    private static final ThreadLocal<RingGeometry> ACTIVE = new ThreadLocal<>();

    private static final ThreadLocal<ServerLevel> LEVEL = new ThreadLocal<>();

    private RingChunkLevelContext() { }

    public static boolean run(@Nullable RingGeometry geometry, BooleanSupplier operation) {
        return run(geometry, null, operation);
    }

    public static boolean run(@Nullable RingGeometry geometry, @Nullable ServerLevel level, BooleanSupplier operation) {
        RingGeometry previous = ACTIVE.get();
        ServerLevel previousLevel = LEVEL.get();
        ACTIVE.set(geometry);
        LEVEL.set(level);
        try {
            return operation.getAsBoolean();
        } finally {
            if (previousLevel == null) LEVEL.remove();
            else LEVEL.set(previousLevel);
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
     * world's update). Provider lookups need the original level but must not
     * keep it alive after unload.
     */
    public static final class Tracker {
        private boolean bound;
        @Nullable private RingGeometry owner;
        @Nullable private WeakReference<ServerLevel> level;

        public void onPropagation() {
            if (!bound) {
                owner = activeGeometry();
                var current = LEVEL.get();
                if (current != null) level = new WeakReference<>(current);
                bound = true;
            }
        }

        public long neighbor(int x, int z) {
            RingGeometry ring = geometry();
            long raw = ChunkPos.asLong(x, z);
            if (ring == null) return raw;
            if (!ExternalChunkSpace.outsideLayout(ring, x, z)) return RingTicketSpace.canonical(raw, ring);
            ServerLevel world = bound ? (level == null ? null : level.get()) : LEVEL.get();
            return RingTicketSpace.canonical(raw, ring, world);
        }

        @Nullable
        public RingGeometry geometry() {
            return bound ? owner : activeGeometry();
        }
    }
}
