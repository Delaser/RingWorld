package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingMacroTerrain;
import dev.ringworld.world.RingRiverWater;
import dev.ringworld.world.RingTickSchedulerAccess;
import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.ticks.WorldGenTickAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Canonicalizes positions committed by a seam-crossing worldgen region. */
@Mixin(WorldGenRegion.class)
abstract class ChunkRegionMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkAccess center;
    @Shadow @Final private WorldGenTickAccess<?> blockTicks;
    @Shadow @Final private WorldGenTickAccess<?> fluidTicks;

    @Unique private RingMacroTerrain ringworld$river;
    @Unique private int ringworld$sea;

    // Resolve the target only after vanilla accepts the local write radius.
    @ModifyVariable(method = "setBlock", argsOnly = true,
            at = @At(value = "INVOKE_ASSIGN",
                    target = "Lnet/minecraft/server/level/WorldGenRegion;getChunk(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private BlockState ringworld$keepChannelOpen(BlockState state,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) BlockPos pos,
            @com.llamalad7.mixinextras.sugar.Local ChunkAccess target) {
        return ringworld$river == null ? state : RingRiverWater.feature(
                state, pos, ringworld$river, ringworld$sea, target);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ringworld$attachGenerationSchedulers(CallbackInfo ci) {
        RingGeometry geometry = geometry();
        if (geometry == null) return;
        if (level.dimension() == Level.OVERWORLD
                && level.getChunkSource().getGenerator() instanceof RingWorldGeneratorAccess access
                && access.ringworld$getGenerationSettings().valleyRiver()) {
            ringworld$river = access.ringworld$riverField(level.getChunkSource().randomState());
            ringworld$sea = level.getSeaLevel();
        }
        ((RingTickSchedulerAccess) blockTicks).ringworld$setGeometry(geometry);
        ((RingTickSchedulerAccess) fluidTicks).ringworld$setGeometry(geometry);
    }

    @ModifyVariable(
            method = "getBlockEntity",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/WorldGenRegion;getChunk(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/chunk/ChunkAccess;",
                    shift = At.Shift.AFTER),
            argsOnly = true)
    private BlockPos ringworld$canonicalReadPosition(BlockPos pos) {
        return canonical(pos);
    }

    /**
     * Preserve vanilla's local write-radius validation, then canonicalize the
     * argument before it is committed to the periodic holder. This keeps
     * pending block-entity NBT coordinates consistent with chunk 99 when a
     * feature writes through the -1 alias, for example.
     */
    @ModifyVariable(
            method = "setBlock",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/WorldGenRegion;getChunk(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/chunk/ChunkAccess;",
                    shift = At.Shift.AFTER),
            argsOnly = true)
    private BlockPos ringworld$canonicalWritePosition(BlockPos pos) {
        return canonical(pos);
    }

    /** Select the holder through its nearby alias while retaining canonical NBT coordinates. */
    @Redirect(
            method = "markPosForPostprocessing",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/WorldGenRegion;getChunk(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess ringworld$getPostProcessingChunkThroughLocalAlias(WorldGenRegion region, BlockPos canonicalPos) {
        RingGeometry geometry = geometry();
        if (geometry == null) return region.getChunk(canonicalPos);
        double referenceX = center.getPos().getMiddleBlockX();
        int aliasX = (int) Math.floor(geometry.nearestImageX(canonicalPos.getX(), referenceX));
        return region.getChunk(new BlockPos(aliasX, canonicalPos.getY(),
                (int) Math.floor(geometry.nearestImageZ(canonicalPos.getZ(), center.getPos().getMiddleBlockZ()))));
    }

    @ModifyVariable(method = "addFreshEntity", at = @At("HEAD"), argsOnly = true)
    private Entity ringworld$canonicalGeneratedEntity(Entity entity) {
        RingGeometry geometry = geometry();
        if (geometry != null) {
            entity.setPos(geometry.wrapX(entity.getX()), entity.getY(), geometry.wrapZ(entity.getZ()));
        }
        return entity;
    }

    @ModifyVariable(method = "ensureCanWrite", at = @At("HEAD"), argsOnly = true)
    private BlockPos ringworld$localWriteCheck(BlockPos pos) {
        RingGeometry ring = geometry();
        if (ring == null || !ring.toroidal()) return pos;
        int x = (int) ring.nearestImageX(pos.getX(), center.getPos().getMiddleBlockX());
        int z = (int) ring.nearestImageZ(pos.getZ(), center.getPos().getMiddleBlockZ());
        return x == pos.getX() && z == pos.getZ() ? pos : new BlockPos(x, pos.getY(), z);
    }

    // WorldGenRegion validates the dependency radius before consulting StaticCache2D.
    // Present a local image there, while retaining canonical structure reference keys.
    @ModifyVariable(method = {"getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "hasChunk"},
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int ringworld$localChunkX(int x) {
        RingGeometry ring = geometry();
        if (ring == null) return x;
        // Notification listeners may look the canonical block back up in this
        // region after a write. Re-enter through the same local X image even
        // when a replacement scheduler built the cache outside our scope.
        int reference = center.getPos().x;
        return Math.abs((long) x - reference) * 2 < ring.circumferenceChunks() ? x
                : dev.ringworld.world.RingChunkCoordinates.nearestImageChunkX(x, reference, ring);
    }

    @ModifyVariable(method = {"getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "hasChunk"},
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int ringworld$localChunkZ(int z) {
        RingGeometry ring = geometry();
        return ring == null || !ring.toroidal() ? z : ring.nearestChunkZ(z, center.getPos().z);
    }

    private BlockPos canonical(BlockPos pos) {
        RingGeometry geometry = geometry();
        if (geometry == null) return pos;
        int x = geometry.wrapBlockX(pos.getX());
        return dev.ringworld.world.RingBlockCoordinates.canonicalBlockPos(pos, geometry);
    }

    private RingGeometry geometry() {
        return RingWorldServer.periodic(level) ? RingWorldServer.geometryFor(level) : null;
    }
}
