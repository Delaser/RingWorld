package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingTickSchedulerAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import dev.ringworld.world.RingMacroTerrain;
import dev.ringworld.world.RingRiverWater;
import dev.ringworld.world.RingWorldGeneratorAccess;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Canonicalizes positions committed by a seam-crossing worldgen region. */
@Mixin(WorldGenRegion.class)
abstract class ChunkRegionMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkAccess center;
    @Shadow @Final private WorldGenTickAccess<?> blockTicks;
    @Shadow @Final private WorldGenTickAccess<?> fluidTicks;

    @Unique private RingGeometry ringworld$geometry;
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
        RingGeometry geometry = RingWorldServer.periodic(level) ? RingWorldServer.geometryFor(level) : null;
        ringworld$geometry = geometry;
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

    /** Worldgen validates distance against the local region before indexing its chunk cache. */
    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int ringworld$localChunkImage(int x) {
        RingGeometry geometry = ringworld$geometry;
        if (geometry == null) return x;
        int centerX = center.getPos().getMiddleBlockX() >> 4;
        if (Math.abs((long)x - centerX) < geometry.circumferenceChunks() / 2) return x;
        return RingChunkCoordinates.nearestImageChunkX(x, centerX, geometry);
    }

    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int ringworld$localChunkZ(int z) {
        return ringworld$geometry == null ? z : ringworld$geometry.nearestChunkZ(z, center.getPos().z());
    }

    // A wrapping structure uses its original piece coordinates. Check the
    // nearest image against vanilla's unchanged step radius and height limits.
    @ModifyVariable(method = "ensureCanWrite", at = @At("HEAD"), argsOnly = true)
    private BlockPos ringworld$localWritePosition(BlockPos pos) {
        var ring = ringworld$geometry;
        if (ring == null || !ring.toroidal()) return pos;
        var origin = center.getPos();
        int dx = pos.getX() - origin.getMinBlockX();
        int dz = pos.getZ() - origin.getMinBlockZ();
        if (Math.abs(dx) < ring.circumferenceBlocks() / 2 && Math.abs(dz) < ring.widthBlocks() / 2) return pos;
        return new BlockPos((int) ring.nearestImageX(pos.getX(), origin.getMinBlockX()), pos.getY(),
                (int) ring.nearestImageZ(pos.getZ(), origin.getMinBlockZ()));
    }

    // 26.2+ uses this shared chunk test for both read diagnostics and writes.
    // Present the nearest local image and retain vanilla's generation-step radius.
    @ModifyVariable(method = "isWithinWriteZone(II)Z", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private int ringworld$localRadiusX(int x) {
        return ringworld$geometry == null || !ringworld$geometry.toroidal() ? x : ringworld$localChunkImage(x);
    }

    @ModifyVariable(method = "isWithinWriteZone(II)Z", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
    private int ringworld$localRadiusZ(int z) {
        return ringworld$geometry == null || !ringworld$geometry.toroidal() ? z : ringworld$localChunkZ(z);
    }

    @ModifyVariable(method = "addFreshEntity", at = @At("HEAD"), argsOnly = true)
    private Entity ringworld$canonicalGeneratedEntity(Entity entity) {
        RingGeometry geometry = ringworld$geometry;
        if (geometry != null) {
            entity.setPos(geometry.wrapX(entity.getX()), entity.getY(), geometry.wrapZ(entity.getZ()));
        }
        return entity;
    }

    private BlockPos canonical(BlockPos pos) {
        RingGeometry geometry = ringworld$geometry;
        if (geometry == null) return pos;
        int x = geometry.wrapBlockX(pos.getX());
        return x == pos.getX() && geometry.wrapBlockZ(pos.getZ()) == pos.getZ() ? pos : new BlockPos(x, pos.getY(), geometry.wrapBlockZ(pos.getZ()));
    }
}
