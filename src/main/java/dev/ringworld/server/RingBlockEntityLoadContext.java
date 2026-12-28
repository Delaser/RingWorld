package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;

/**
 * Preserves a saved periodic alias long enough for {@code LevelChunk} to
 * detect an old canonical/alias block-entity collision without losing NBT.
 */
public final class RingBlockEntityLoadContext {
    private static final ThreadLocal<RingGeometry> ACTIVE_GEOMETRY = new ThreadLocal<>();

    private RingBlockEntityLoadContext() { }

    public static void withGeometry(RingGeometry geometry, Runnable action) {
        RingGeometry previous = ACTIVE_GEOMETRY.get();
        ACTIVE_GEOMETRY.set(geometry);
        try {
            action.run();
        } finally {
            if (previous == null) ACTIVE_GEOMETRY.remove();
            else ACTIVE_GEOMETRY.set(previous);
        }
    }

    public static BlockPos restoreSavedAlias(ChunkPos owner, CompoundTag tag, BlockPos vanillaPosition) {
        RingGeometry geometry = ACTIVE_GEOMETRY.get();
        return geometry == null
                ? vanillaPosition
                : restoreSavedAlias(geometry, owner, tag, vanillaPosition);
    }

    public static boolean isActive() {
        return ACTIVE_GEOMETRY.get() != null;
    }

    /**
     * Returns the geometry owned by the current thread's active load callback,
     * or {@code null} outside {@link #withGeometry}.
     *
     * <p>This narrow accessor exists for ownership repair during block-entity
     * deserialization before {@code BlockEntity.level} is attached. The value
     * is valid only while the current thread remains inside that callback and
     * must never be cached beyond it.</p>
     */
    public static RingGeometry activeGeometryOrNull() {
        return ACTIVE_GEOMETRY.get();
    }

    static BlockPos restoreSavedAlias(RingGeometry geometry, ChunkPos owner,
                                      CompoundTag tag, BlockPos vanillaPosition) {
        int x = tag.getIntOr("x", Integer.MIN_VALUE);
        int z = tag.getIntOr("z", Integer.MIN_VALUE);
        if (x == vanillaPosition.getX() && z == vanillaPosition.getZ()) return vanillaPosition;
        if (x == Integer.MIN_VALUE || z == Integer.MIN_VALUE
                || tag.getIntOr("y", Integer.MIN_VALUE) != vanillaPosition.getY()) return vanillaPosition;

        // Keep the raw key only when vanilla's correction is exactly the periodic
        // destination in this physical chunk. Other wrong-chunk repairs stand.
        BlockPos raw = new BlockPos(x, vanillaPosition.getY(), z);
        BlockPos target = RingBlockEntityOwnership.repairTarget(raw, geometry, owner.x(), owner.z());
        return target.equals(vanillaPosition) ? raw : vanillaPosition;
    }
}
