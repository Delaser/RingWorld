package dev.ringworld.mixin;

import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Unique;
import java.util.IdentityHashMap;
import java.util.Map;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingChunkFilter;
import dev.ringworld.world.RingCameraSpace;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;

/** Makes chunk visibility use the nearest periodic image for each player. */
@Mixin(ChunkMap.class)
abstract class ServerChunkLoadingManagerMixin implements RingCameraSpace.Grants {
    @Override public RingChunkFilter ringworld$cameraGrant(ServerPlayer player) {
        return ringworld$cameras.get(player);
    }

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
        long canonical = dev.ringworld.world.RingTicketSpace.canonical(level, packedPos);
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

    @Shadow @Final private BlockableEventLoop<Runnable> mainThreadExecutor;

    // The ticking future has already done all generation and lighting work.
    // Avoid queuing its send callback behind more generation for an active
    // remote eye. Still enqueue (never inline) and let vanilla pick watchers
    // at execution time, including revocations between enqueue and delivery.
    @Redirect(method = "prepareTickingChunk", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;thenAcceptAsync(Ljava/util/function/Consumer;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> ringworld$deliverReadyCameraChunk(CompletableFuture<Object> ready,
            Consumer<Object> send, Executor sorted, ChunkHolder holder) {
        return ready.thenAcceptAsync(send, task -> {
            if (level.getServer().isSameThread() && !ringworld$cameras.isEmpty()) {
                for (RingChunkFilter filter : ringworld$cameras.values()) {
                    if (filter.nearCamera(holder.getPos())) {
                        mainThreadExecutor.tell(task);
                        return;
                    }
                }
            }
            sorted.execute(task);
        });
    }

    @Shadow private int viewDistance;
    @Shadow protected abstract void updateChunkTracking(ServerPlayer player, ChunkPos pos,
            MutableObject<ClientboundLevelChunkWithLightPacket> packet, boolean wasTracked, boolean isTracked);

    @Unique private final Map<ServerPlayer, RingChunkFilter> ringworld$cameras = new IdentityHashMap<>();
    @Unique private final Map<ServerPlayer, RingChunkFilter.Watch> ringworld$filters = new IdentityHashMap<>();

    @Unique
    private void ringworld$updateWatch(ServerPlayer player) {
        RingChunkFilter next = new RingChunkFilter(player.getLastSectionPos().chunk(),
                dev.ringworld.world.RingFilmWindow.watchRadius(level, viewDistance),
                RingWorldServer.geometryFor(level));
        RingChunkFilter.Watch watch = ringworld$filters.get(player);
        RingChunkFilter previous = watch == null ? null : watch.filter();
        ringworld$filters.put(player, new RingChunkFilter.Watch(next,
                watch == null ? level.getServer().getTickCount() : watch.joinTick()));
        Consumer<ChunkPos> add = pos -> updateChunkTracking(player, pos, new MutableObject<>(), false, true);
        // This replaces the flat diff before the normal move tail. Include only
        // an active secondary view, leaving the player's section and tickets alone.
        var eye = player.getCamera();
        RingChunkFilter camera = eye instanceof RingCameraSpace.Secondary && !eye.isRemoved()
                && eye.level() == level ? new RingChunkFilter(eye.chunkPosition(), next.viewDistance(),
                        RingWorldServer.geometryFor(level)) : null;
        RingChunkFilter lastCamera = camera == null ? ringworld$cameras.remove(player)
                : ringworld$cameras.put(player, camera);
        RingChunkFilter.diffWindows(previous, lastCamera, next, camera, add,
                pos -> updateChunkTracking(player, pos, new MutableObject<>(), true, false));
    }

    // Vanilla has already registered the player and updated distance-manager tickets here.
    @Inject(method = "updatePlayerStatus", at = @At(value = "FIELD", ordinal = 0,
            target = "Lnet/minecraft/server/level/ChunkMap;viewDistance:I"), cancellable = true)
    private void ringworld$watchOnJoinOrLeave(ServerPlayer player, boolean tracking, CallbackInfo ci) {
        if (!RingWorldServer.periodic(level)) return;
        if (tracking) ringworld$updateWatch(player);
        else {
            RingChunkFilter.Watch previous = ringworld$filters.remove(player);
            RingChunkFilter camera = ringworld$cameras.remove(player);
            if (previous != null) RingChunkFilter.diffWindows(previous.filter(), camera, null, null, pos -> {}, pos ->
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
        // A provider chooses its own watchers and simulation distance for claimed sections.
        if (dev.ringworld.world.ExternalChunkSpace.owns(level, RingWorldServer.geometryFor(level), pos.x, pos.z)) return;
        List<ServerPlayer> result = new ArrayList<>();
        int tick = level.getServer().getTickCount();
        ringworld$filters.forEach((player, watch) -> {
            RingChunkFilter filter = watch.filter();
            boolean body = filter.contains(pos.x, pos.z, true);
            if (!body) filter = ringworld$cameras.get(player);
            if (filter != null && (body || filter.contains(pos.x, pos.z, true))
                    && (!borderOnly || ringworld$isBorder(filter, pos) || (body && watch.arrivalLight(pos, tick)))) {
                result.add(player);
            }
        });
        cir.setReturnValue(result);
    }

    @Unique
    private static boolean ringworld$isBorder(RingChunkFilter filter, ChunkPos pos) {
        // The finite rim is also a light propagation boundary even when
        // the watch window extends into the empty exterior.
        if (!filter.toroidal() && (pos.z == filter.minChunkZ() || pos.z == filter.maxChunkZ())) return true;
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
        // A provider chooses its own watchers and simulation distance for claimed sections.
        if (dev.ringworld.world.ExternalChunkSpace.owns(level, RingWorldServer.geometryFor(level), pos.x, pos.z)) return;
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
}
