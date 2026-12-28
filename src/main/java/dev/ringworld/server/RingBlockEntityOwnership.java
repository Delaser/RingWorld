package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.mixin.BlockEntityPositionAccessor;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.List;

/** Lossless reconciliation after all directly loaded block entities are known. */
public final class RingBlockEntityOwnership {
    private RingBlockEntityOwnership() { }

    /**
     * Keeps an exact legacy alias addressable while either its live owner or
     * its still-packed NBT exists. Canonicalizing a pending alias during save
     * would overwrite or duplicate the canonical payload before reconciliation.
     */
    public static BlockPos saveOrRemovalPosition(BlockPos requested, BlockPos canonical,
                                                 boolean exactLive, boolean exactPending) {
        return !canonical.equals(requested) && (exactLive || exactPending)
                ? requested
                : canonical;
    }

    // A repair may change a legacy key, but it must never move data to another chunk.
    static boolean ownsRepairTarget(int chunkX, int chunkZ, BlockPos target) {
        return (target.getX() >> 4) == chunkX && (target.getZ() >> 4) == chunkZ;
    }

    public static BlockPos repairTarget(BlockPos saved, RingGeometry geometry, int ownerX, int ownerZ) {
        int x = geometry.wrapBlockX(saved.getX());
        int z = geometry.wrapBlockZ(saved.getZ());
        if (x == saved.getX() && z == saved.getZ()) return saved;
        var target = new BlockPos(x, saved.getY(), z);
        return ownsRepairTarget(ownerX, ownerZ, target) ? target : saved;
    }

    public static void reconcileLoadedAliases(LevelChunk chunk, RingGeometry geometry) {
        for (BlockPos alias : List.copyOf(chunk.getBlockEntities().keySet())) {
            BlockPos canonical = repairTarget(alias, geometry, chunk.getPos().x, chunk.getPos().z);
            if (canonical.equals(alias)) continue;
            BlockEntity aliasEntity = chunk.getBlockEntities().get(alias);
            if (aliasEntity == null) continue;
            BlockEntity canonicalOwner = chunk.getBlockEntities().get(canonical);
            boolean canonicalPending = chunk.getBlockEntityNbt(canonical) != null;
            if (canonicalOwner != null || canonicalPending) {
                RingWorldMod.LOGGER.warn(
                        "Preserving conflicting saved alias block entity {} at {} because canonical {} "
                                + "also has saved data; back up the world and recover both inventories manually",
                        aliasEntity.getType(), alias, canonical);
                continue;
            }
            chunk.removeBlockEntity(alias);
            chunk.getBlockEntities().remove(alias, aliasEntity);
            ((BlockEntityPositionAccessor) aliasEntity).ringworld$setWorldPosition(canonical);
            chunk.addAndRegisterBlockEntity(aliasEntity);
            RingWorldMod.LOGGER.info("Repaired lone saved alias block entity {} from {} to canonical {}",
                    aliasEntity.getType(), alias, canonical);
        }
    }
}
