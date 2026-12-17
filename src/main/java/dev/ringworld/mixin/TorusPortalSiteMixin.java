package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingTorusPortals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.BlockUtil;
import net.minecraft.world.level.ChunkPos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.PortalForcer;
import net.minecraft.world.ticks.LevelChunkTicks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PortalForcer.class)
abstract class TorusPortalSiteMixin {
    @Shadow @Final private ServerLevel level;

    @Unique private final Map<Long, List<BlockPos>> ringworld$pendingLava = new HashMap<>();

    @Unique
    private int ringworld$ceiling() {
        return Math.min(level.getMaxBuildHeight(), level.getMinBuildHeight() + level.getLogicalHeight());
    }

    // The fallback platform never calls canHostFrame. Limit its input as well.
    @ModifyVariable(method = "createPortal", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockPos ringworld$limitNewTorusExit(BlockPos origin) {
        if (level.dimension() != Level.NETHER || RingNether.geometry(level.getServer()) == null) return origin;
        int y = RingTorusPortals.creationY(origin.getY(), ringworld$ceiling());
        return y == origin.getY() ? origin : origin.atY(y);
    }

    @Inject(method = "createPortal", at = @At("HEAD"))
    private void ringworld$beginSelection(BlockPos origin, Direction.Axis axis,
            CallbackInfoReturnable<Optional<BlockUtil.FoundRectangle>> cir) {
        ringworld$pendingLava.clear();
    }

    @Inject(method = "createPortal", at = @At("RETURN"))
    private void ringworld$endSelection(BlockPos origin, Direction.Axis axis,
            CallbackInfoReturnable<Optional<BlockUtil.FoundRectangle>> cir) {
        ringworld$pendingLava.clear();
    }

    @Unique
    private boolean ringworld$walkable(BlockPos feet) {
        BlockPos floor = feet.below();
        var support = level.getBlockState(floor);
        return !support.is(Blocks.MAGMA_BLOCK) && support.isCollisionShapeFullBlock(level, floor)
                && level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir();
    }

    /** A dry floor can be downstream of a still-descending lava fall.
     * Check only already loaded tick queues. Never edit a player's exit or
     * trigger extra generation to assess a candidate.
     */
    @Inject(method = "canHostFrame", at = @At("RETURN"), cancellable = true)
    private void ringworld$avoidUnsettledLava(BlockPos origin, BlockPos.MutableBlockPos scratch,
            Direction along, int offset, CallbackInfoReturnable<Boolean> cir) {
        if (offset != 0 || !cir.getReturnValue() || level.dimension() != Level.NETHER) return;
        var ring = RingNether.geometry(level.getServer());
        if (ring == null) return;
        if (!RingTorusPortals.belowRoof(origin.getY(), ringworld$ceiling())) {
            cir.setReturnValue(false);
            return;
        }
        // Vanilla also considers partial sites. A valid frame on top of a
        // fungus can have a wall on one side and open air below the other.
        // Leave a supported step for both players in either direction.
        Direction side = along.getClockWise();
        for (int i = 0; i < 2; i++) {
            BlockPos foot = origin.relative(along, i);
            if (!ringworld$walkable(foot.relative(side)) || !ringworld$walkable(foot.relative(side.getOpposite()))) {
                cir.setReturnValue(false);
                return;
            }
        }
        int range = RingTorusPortals.FLOW_MARGIN;
        int x = origin.getX(), z = origin.getZ();
        for (int cx = (x - range) >> 4; cx <= (x + range + 1) >> 4; cx++) {
            for (int cz = (z - range) >> 4; cz <= (z + range + 1) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(
                        Math.floorMod(cx, ring.circumferenceChunks()), ring.wrapChunkZ(cz));
                if (chunk == null || !(chunk.getFluidTicks() instanceof LevelChunkTicks<?> ticks)) continue;
                if (ticks.count() == 0) continue;
                // getAll() omits saved ticks until a chunk begins ticking.
                // Include pending ticks without unpacking or advancing either queue.
                var falls = ringworld$pendingLava.computeIfAbsent(ChunkPos.asLong(cx, cz),
                        ignored -> {
                            var pending = ((TorusPendingTicksAccessor) ticks).ringworld$pendingTicks();
                            var queued = ticks.getAll().filter(t -> t.type() == Fluids.LAVA)
                                    .map(t -> t.pos().immutable());
                            if (pending == null) return queued.toList();
                            return java.util.stream.Stream.concat(queued, pending.stream()
                                    .filter(t -> t.type() == Fluids.LAVA)
                                    .map(t -> t.pos().immutable())).toList();
                        });
                for (BlockPos fall : falls) {
                    if (RingTorusPortals.couldFlood(ring, origin, along, fall)) {
                        cir.setReturnValue(false);
                        return;
                    }
                }
            }
        }
    }
}
