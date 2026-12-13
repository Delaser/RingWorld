package dev.ringworld.mixin;

import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Unique;
import java.util.IdentityHashMap;
import java.util.Map;
import com.mojang.datafixers.util.Either;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingChunkFilter;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingWorldConfig;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;

/** Makes chunk visibility use the nearest periodic image for each player. */
@Mixin(ChunkMap.class)
abstract class ServerChunkLoadingManagerMixin {
    @Shadow @Final private ServerLevel level;

    @Inject(method = "updateChunkScheduling", at = @At("HEAD"))
    private void ringworld$auditCanonicalHolderCreation(long packedPos, int ticketLevel,
                                                        @Nullable ChunkHolder holder, int previousLevel,
                                                        CallbackInfoReturnable<ChunkHolder> cir) {
        if (!RingWorldServer.periodic(level) || !RingWorldConfig.load().testMode()) return;
        ChunkPos pos = new ChunkPos(packedPos);
        int circumferenceChunks = RingWorldServer.geometryFor(level).circumferenceChunks();
        if (pos.x < 0 || pos.x >= circumferenceChunks) {
            RingWorldServer.recordNonCanonicalHolderRequest();
        }
    }

    @Redirect(
            method = "getChunkRangeFuture",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;getUpdatingChunkIfPresent(J)Lnet/minecraft/server/level/ChunkHolder;"))
    private ChunkHolder ringworld$getPeriodicRegionHolder(ChunkMap manager, long packedPos) {
        ChunkMapAccessor accessor = (ChunkMapAccessor) manager;
        if (!RingWorldServer.periodic(level)) {
            return accessor.ringworld$getUpdatingChunkIfPresent(packedPos);
        }
        ChunkPos pos = new ChunkPos(packedPos);
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        long canonical = ChunkPos.asLong(RingChunkCoordinates.wrapChunkX(pos.x, geometry), geometry.wrapChunkZ(pos.z));
        return accessor.ringworld$getUpdatingChunkIfPresent(canonical);
    }

    /** Keep the player's loading/watch center in the finite canonical graph. */
    @Redirect(
            method = {"updatePlayerStatus", "updatePlayerPos", "move", "tick()V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/SectionPos;of(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"))
    private net.minecraft.core.SectionPos ringworld$canonicalWatchedSection(EntityAccess entity) {
        net.minecraft.core.SectionPos actual = net.minecraft.core.SectionPos.of(entity);
        if (!RingWorldServer.periodic(level)) return actual;
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        return net.minecraft.core.SectionPos.of(
                RingChunkCoordinates.wrapChunkX(actual.x(), geometry),
                actual.y(), geometry.wrapChunkZ(actual.z()));
    }

    @Shadow private int viewDistance;
    @Shadow protected abstract void updateChunkTracking(ServerPlayer player, ChunkPos pos,
            MutableObject<ClientboundLevelChunkWithLightPacket> packet, boolean wasTracked, boolean isTracked);

    @Unique private final Map<ServerPlayer, RingChunkFilter> ringworld$filters = new IdentityHashMap<>();

    @Unique
    private void ringworld$updateWatch(ServerPlayer player) {
        RingChunkFilter next = new RingChunkFilter(player.getLastSectionPos().chunk(),
                dev.ringworld.world.RingFilmWindow.watchRadius(level, viewDistance),
                RingWorldServer.geometryFor(level));
        RingChunkFilter previous = ringworld$filters.put(player, next);
        Consumer<ChunkPos> add = pos -> updateChunkTracking(player, pos, new MutableObject<>(), false, true);
        if (previous == null) next.forEach(add);
        else RingChunkFilter.forEachChanged(previous, next, add,
                pos -> updateChunkTracking(player, pos, new MutableObject<>(), true, false));
    }

    // Vanilla has already registered the player and updated distance-manager tickets here.
    @Inject(method = "updatePlayerStatus", at = @At(value = "FIELD", ordinal = 0,
            target = "Lnet/minecraft/server/level/ChunkMap;viewDistance:I"), cancellable = true)
    private void ringworld$watchOnJoinOrLeave(ServerPlayer player, boolean tracking, CallbackInfo ci) {
        if (!RingWorldServer.periodic(level)) return;
        if (tracking) ringworld$updateWatch(player);
        else {
            RingChunkFilter previous = ringworld$filters.remove(player);
            if (previous != null) previous.forEach(pos ->
                    updateChunkTracking(player, pos, new MutableObject<>(), true, false));
        }
        ci.cancel();
    }

    // The entity tracker, ticket graph, and vanilla center packet run before the flat watch diff.
    @Inject(method = "move", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/core/SectionPos;x()I"), cancellable = true)
    private void ringworld$watchOnMove(ServerPlayer player, CallbackInfo ci) {
        if (!RingWorldServer.periodic(level)) return;
        ringworld$updateWatch(player);
        ci.cancel();
    }

    @Inject(method = "setViewDistance", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/level/ChunkMap;updatingChunkMap:Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;"),
            cancellable = true)
    private void ringworld$resizeWatch(int distance, CallbackInfo ci) {
        if (!RingWorldServer.periodic(level)) return;
        // Vanilla also sets the initial distance during ChunkMap construction.
        if (ringworld$filters == null) return;
        ringworld$filters.keySet().forEach(this::ringworld$updateWatch);
        ci.cancel();
    }

    @Inject(method = "getPlayers(Lnet/minecraft/world/level/ChunkPos;Z)Ljava/util/List;",
            at = @At("HEAD"), cancellable = true)
    private void ringworld$periodicUpdateWatchers(ChunkPos pos, boolean borderOnly,
                                                  CallbackInfoReturnable<List<ServerPlayer>> cir) {
        if (!RingWorldServer.periodic(level)) return;
        List<ServerPlayer> result = new ArrayList<>();
        ringworld$filters.forEach((player, filter) -> {
            if (filter.contains(pos.x, pos.z, true) && (!borderOnly || ringworld$isBorder(filter, pos))) {
                result.add(player);
            }
        });
        cir.setReturnValue(result);
    }

    @Unique
    private static boolean ringworld$isBorder(RingChunkFilter filter, ChunkPos pos) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!filter.contains(pos.x + dx, pos.z + dz, true)) return true;
            }
        }
        return false;
    }

    @Inject(method = "playerIsCloseEnoughForSpawning", at = @At("HEAD"), cancellable = true)
    private void ringworld$periodicTickDistance(ServerPlayer player, ChunkPos pos,
                                                 CallbackInfoReturnable<Boolean> cir) {
        if (!RingWorldServer.periodic(level)) return;
        if (player.isSpectator()) {
            cir.setReturnValue(false);
            return;
        }
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        double chunkCenterX = net.minecraft.core.SectionPos.sectionToBlockCoord(pos.x, 8);
        double chunkCenterZ = net.minecraft.core.SectionPos.sectionToBlockCoord(pos.z, 8);
        double dx = geometry.shortestCircumferenceDelta(player.getX(), chunkCenterX);
        double dz = geometry.deltaZ(player.getZ(), chunkCenterZ);
        cir.setReturnValue(dx * dx + dz * dz < 16_384.0);
    }


    @Unique private boolean ringworld$recheckingRange;

    // On 1.20.1 the first FULL range can fail during the initial ticket update,
    // leaving a loaded holder with no entity-section visibility indefinitely.
    // Retry the native 3x3 or 5x5 range once after the update. Never promote a partial
    // range, pin neighbours, or replace a failure on a retired holder.
    @Inject(method = "prepareEntityTickingChunk", at = @At("RETURN"), cancellable = true)
    private void ringworld$recheckRange(ChunkHolder holder,
            CallbackInfoReturnable<CompletableFuture<Either<LevelChunk, ChunkHolder.ChunkLoadingFailure>>> cir) {
        ringworld$retryPromotion(holder, cir, true);
    }

    @Inject(method = "prepareTickingChunk", at = @At("RETURN"), cancellable = true)
    private void ringworld$recheckBlocks(ChunkHolder holder,
            CallbackInfoReturnable<CompletableFuture<Either<LevelChunk, ChunkHolder.ChunkLoadingFailure>>> cir) {
        ringworld$retryPromotion(holder, cir, false);
    }

    @Unique
    private void ringworld$retryPromotion(ChunkHolder holder,
            CallbackInfoReturnable<CompletableFuture<Either<LevelChunk, ChunkHolder.ChunkLoadingFailure>>> cir,
            boolean entities) {
        if (ringworld$recheckingRange || level.dimension() != Level.NETHER || !RingWorldServer.periodic(level)) return;
        var ring = RingWorldServer.geometryFor(level);
        var pos = holder.getPos();
        int radius = entities ? 2 : 1;
        if (pos.x >= radius && pos.x < ring.circumferenceChunks() - radius
                && pos.z >= radius && pos.z < ring.widthBlocks() / 16 - radius) return;
        ChunkMap map = (ChunkMap) (Object) this;
        var server = level.getServer();
        cir.setReturnValue(cir.getReturnValue().thenCompose(result -> {
            if (result.left().isPresent()) return CompletableFuture.completedFuture(result);
            return CompletableFuture.completedFuture(result).thenComposeAsync(failure -> {
                if (!holder.getFullStatus().isOrAfter(entities ? FullChunkStatus.ENTITY_TICKING : FullChunkStatus.BLOCK_TICKING)
                        || ((ChunkMapAccessor) map).ringworld$getUpdatingChunkIfPresent(pos.toLong()) != holder)
                    return CompletableFuture.completedFuture(failure);
                ringworld$recheckingRange = true;
                try {
                    if (Boolean.getBoolean("ringworld.torusTrain"))
                        dev.ringworld.RingWorldMod.LOGGER.info("[torus-retry] {} radius={} {}", pos, radius, result);
                    return entities ? map.prepareEntityTickingChunk(holder) : map.prepareTickingChunk(holder);
                } finally {
                    ringworld$recheckingRange = false;
                }
            }, task -> server.tell(new TickTask(server.getTickCount(), task)));
        }));
    }
}
