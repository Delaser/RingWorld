package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.AtlasPregenerationHandle;
import dev.ringworld.world.AtlasPregenerationHeadlessPolicy;
import dev.ringworld.world.AtlasPregenerationListener;
import dev.ringworld.world.AtlasPregenerationOptions;
import dev.ringworld.world.AtlasPregenerationProgress;
import dev.ringworld.world.AtlasPregenerationResult;
import dev.ringworld.world.AtlasPregenerationState;
import dev.ringworld.world.RingAtlasPregenerationCursor;
import dev.ringworld.world.RingAtlasSurfaceInvalidation;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingWorldConfig;
import dev.ringworld.world.RingWorldSettings;
import dev.ringworld.world.RingWorldStorageAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Util;
import net.minecraft.util.thread.TaskScheduler;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * The single server-thread owner of a RingWorld Overworld terrain atlas.
 *
 * <p>This service deliberately contains no Fabric registrations. The Fabric
 * adapter calls its lifecycle, chunk-capture, and tile-publication methods;
 * all live Atlas mutations, cursor advancement, and job state live here so
 * there is never a competing scheduler or atlas writer.</p>
 */
public final class RingAtlasPregenerationService {
    public static final int SAVE_INTERVAL_TICKS = 200;
    public static final int TILE_PUBLICATION_INTERVAL_TICKS = 20;
    public static final int RECAPTURE_CELLS_PER_TICK = 64;
    private static final int TEARDOWN_RELEASE_ATTEMPTS = 3;
    private static final String CACHE_FILE = "terrain-atlas.rwat.gz";
    private static final String LEGACY_CACHE_FILE = "ringworld-terrain-atlas.rwat.gz";
    private static final String CACHE_DIRECTORY = RingWorldMod.MOD_ID;
    private static final Map<ServerLevel, WorldState> WORLDS = new IdentityHashMap<>();
    private static final AtlasPregenerationListener NOOP_LISTENER = progress -> { };
    private RingAtlasPregenerationService() { }

    /**
     * Distinct by identity from every vanilla ticket and never persisted.
     * Keep initialization behind the runtime scheduling path: loading this
     * service only for pure path helpers must not bootstrap Minecraft's
     * built-in registries in unit tests.
     */
    private static TicketType atlasLoadingTicket() {
        return AtlasLoadingTicketHolder.INSTANCE;
    }

    private static final class AtlasLoadingTicketHolder {
        private static final TicketType INSTANCE = new TicketType(
                TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);
    }

    public static void load(ServerLevel world) { load(world, true); }

    /**
     * Loads the one authoritative atlas state. The Fabric headless adapter
     * passes {@code false} so it can attach the stop-on-complete intent before
     * a normal background writer is allowed to start.
     */
    public static void load(ServerLevel world, boolean allowBackgroundAutostart) {
        if (world.dimension() != Level.OVERWORLD) return;
        requireServerThread(world);
        RingWorldSettings settings = RingWorldSettings.get(world);
        RingGeometry geometry = settings.geometry();
        long hash = RingTerrainAtlas.worldHash(settings);
        Path path = cachePath(world);
        if (WORLDS.values().stream().anyMatch(existing -> existing.path.equals(path))) {
            throw new IllegalStateException("Atlas state already owns " + path + "; finish unload before replacement");
        }
        Path legacyPath = legacyCachePath(world);
        int sampleStep = RingTerrainAtlas.SAMPLE_STEP_BLOCKS;
        RingTerrainAtlas.StorageLoad storage = RingTerrainAtlas.loadStorage(
                path, legacyPath, geometry, hash, sampleStep);
        RingTerrainAtlas atlas = storage.atlas();
        logLoad(storage.status(), path, legacyPath, atlas);
        WorldState state = new WorldState(atlas, path,
                storage.status() == RingTerrainAtlas.StorageStatus.INVALID_CURRENT
                        || storage.status() == RingTerrainAtlas.StorageStatus.INVALID_LEGACY);
        RingRegionUpgradeScan.enable(world.getChunkSource().chunkMap.chunkScanner());
        WORLDS.put(world, state);
        ((RingAtlasLightBatch.Owner) world).ringworld$lightMailbox().open();
        if (allowBackgroundAutostart && RingWorldConfig.load().pregenerateTerrainAtlas()) {
            pregenerate(world, AtlasPregenerationOptions.backgroundDefaults(), NOOP_LISTENER);
        } else {
            // Config false deliberately leaves the same observable handle in
            // IDLE. Player chunk capture still mutates this atlas, while a
            // later explicit matching start can transition the handle once.
            state.job = new Job(world, state, AtlasPregenerationOptions.backgroundDefaults(), NOOP_LISTENER);
            if (state.atlas.isComplete() && !state.checkpoints.dirty()) state.job.completeAlreadyVerified();
        }
    }

    public static void unload(ServerLevel world) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state == null) return;
        drainBeforeStop(world, state);
        // Level unload can run after the chunk source has evicted the result
        // named by an already-completed load future. Never resolve that result
        // during teardown: cancel/release its ticket and leave the selected
        // cursor unadvanced so durable atlas cells remain the resume journal.
        // Do not discard the only retained request before its loading ticket
        // is actually released. Persistent release failure is exceptional and
        // fails this unload closed with the state still reachable.
        if (state.job != null) state.job.cancelForUnload();
        if (!flushCheckpoint(state)) throw new IllegalStateException("could not flush Atlas on world unload");
        if (state.probe != null) state.probe.close(state.atlas);
        state.checkpoints.close();
        WORLDS.remove(world, state);
    }

    public static AtlasPregenerationHandle pregenerate(ServerLevel world,
                                                         AtlasPregenerationOptions options,
                                                         AtlasPregenerationListener listener) {
        requireOverworld(world);
        requireServerThread(world);
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(listener, "listener");
        requireSupportedPolicy(options);
        WorldState state = requireState(world);
        Job active = state.job;
        if (active != null) {
            boolean replaceIdle = AtlasPregenerationHeadlessPolicy.mayReplaceIdleHandle(
                    active.state, options);
            RingAtlasJobReplacementPolicy.Decision replacement =
                    RingAtlasJobReplacementPolicy.decide(
                            active.state, replaceIdle, active.requests.inFlight() != 0);
            if (replacement == RingAtlasJobReplacementPolicy.Decision.BLOCK_OUTSTANDING_REQUEST) {
                // A failed ticket release remains attached to this job so the
                // normal tick path can retry close(). Replacing the terminal
                // job here would orphan that retained loading ticket.
                throw new IllegalStateException(
                        RingAtlasJobReplacementPolicy.OUTSTANDING_REQUEST_MESSAGE);
            }
            if (replacement == RingAtlasJobReplacementPolicy.Decision.REPLACE) {
                // Config-disabled startup creates an observable IDLE
                // background handle. Terminal handles are also restartable,
                // but only after every retained request has been released.
                active = null;
            }
        }
        if (active != null && !active.state.isTerminal()) {
            if (!active.options.sharesExecutionPolicyWith(options)) {
                throw new IllegalStateException("a RingWorld atlas pregeneration job is already active with different options");
            }
            active.addListener(listener);
            if (active.state == AtlasPregenerationState.IDLE) active.transition(AtlasPregenerationState.RUNNING);
            return active;
        }
        Job job = new Job(world, state, options, listener);
        state.job = job;
        if (state.atlas.isComplete() && !state.checkpoints.dirty()) {
            // A loaded, complete cache was already validated by loadStorage.
            job.completeAlreadyVerified();
        } else {
            job.transition(AtlasPregenerationState.RUNNING);
        }
        return job;
    }

    public static Optional<AtlasPregenerationHandle> active(ServerLevel world) {
        WorldState state = WORLDS.get(world);
        return state == null || state.job == null ? Optional.empty() : Optional.of(state.job);
    }

    public static RingTerrainAtlas atlas(ServerLevel world) {
        return requireState(world).atlas;
    }

    /**
     * Called only when the server is about to park between ticks. A future can become ready
     * during that wait. Consume it on the owner thread and refill its lease without waiting
     * another tick. Pauses, checkpoint transitions and completion still run at tick end.
     */
    public static void consumeWhileIdle(MinecraftServer server) {
        if (!server.isSameThread() || !server.isRunning() || server.isPaused() || server.getPendingTasksCount() != 0) return;
        ServerLevel world = server.getLevel(Level.OVERWORLD);
        WorldState state = WORLDS.get(world);
        if (state == null || state.stopping) return;
        Job job = state.job;
        if (job == null || job.cancelRequested || job.state != AtlasPregenerationState.RUNNING
                || state.atlas.isComplete() || job.requestLimit() == 1
                || (job.adaptive.automatic() && job.requestLimit() < RingAtlasCaptureBudget.MAX_CHUNKS)
                || world.getChunkSource().getPendingTasksCount() >= job.options.pendingTaskSoftLimit()
                || !job.requests.hasReady() || job.waitForWrites()) return;
        RingAtlasCaptureBudget budget = state.captureBudget;
        long remaining = server.getNextTickTime() - Util.getNanos();
        if (!budget.enterIdle(server.getTickCount(), job.requestLimit(), remaining)) return;

        int previous = budget.captured();
        int captured = previous;
        long start = System.nanoTime();
        try {
            // Charge active time only. Reserve the first slot for player loads even if they
            // arrived between the end-of-tick capture and the completion of a requested chunk.
            long accountingStart = start - budget.spent();
            if (captured == 0) captured = processLoadedCaptures(world, state, accountingStart, 0, 1);
            captured = consumeFuture(world, state, accountingStart, captured);
            if (!state.stopping && !state.atlas.isComplete()) job.admitRequests(true);
        } finally {
            long cost = System.nanoTime() - start;
            budget.leaveIdle(captured, cost);
            if (Boolean.getBoolean("ringworld.atlasCaptureTimings")) {
                recordCaptureTimings(state, captured - previous, cost);
                state.idleCaptures += captured - previous;
                state.maxIdleNanos = Math.max(state.maxIdleNanos, cost);
                if (cost >= remaining) state.idleOverruns++;
            }
        }
    }

    /** Called from the normal end-level tick on the owning server thread. */
    public static void tick(ServerLevel world) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state == null) return;
        state.ticks++;
        pollCheckpoint(state);
        // Completed/paused jobs still supply the live player's adaptive capture policy.
        if (state.job != null && !state.stopping) state.job.updateRequestLimit();
        long captureStart = System.nanoTime();
        int captured = 0;
        if (!state.stopping) {
            captured = processLoadedCaptures(world, state, captureStart, captured, 1);
        }
        captured = consumeFuture(world, state, captureStart, captured);
        if (!state.stopping) {
            captured = processLoadedCaptures(world, state, captureStart, captured, RingAtlasCaptureBudget.MAX_CHUNKS);
        }
        long elapsed = System.nanoTime() - captureStart;
        state.captureBudget.afterTickCapture(world.getServer().getTickCount(), captured, elapsed);
        if (Boolean.getBoolean("ringworld.atlasCaptureTimings")) recordCaptureTimings(state, captured, elapsed);
        ((RingAtlasLightBatch.Owner) world).ringworld$lightMailbox().drain(false);
        refreshPublishedLight(world, state, 1);
        processRecaptures(world, state);
        if (!state.stopping && state.recolour != null && !state.recolour.complete()) {
            state.recolour.tick(world, chunk -> captureChunk(world, chunk, state, true).changed());
        }
        commitPendingRevision(state);
        Job job = state.job;
        if (job != null) {
            job.tick();
            if (state.ticks % job.options.progressIntervalTicks() == 0) job.refreshProgress();
        }
        if (!state.stopping && state.ticks % SAVE_INTERVAL_TICKS == 0) {
            state.checkpoints.request(state.atlas, false);
        }
        state.checkpoints.advance(state.atlas);
        if (state.probe != null && !state.checkpoints.busy()) state.probe.tick(world.getServer(), state.atlas);
        if (Boolean.getBoolean("ringworld.atlasCaptureTimings")) logCaptureTimings(world, state);
    }

    /** Player-loaded chunks populate the same Atlas through its bounded owner-thread queue. */
    public static void captureLoadedChunk(ServerLevel world, LevelChunk chunk) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state != null && !state.stopping) {
            var geometry = state.atlas.geometry();
            var position = chunk.getPos();
            if (state.recolour != null) state.recolour.onLoad(position);
            if (position.x() >= 0 && position.x() < geometry.circumferenceChunks()
                    && position.z() >= geometry.minChunkZ()
                    && position.z() < geometry.minChunkZ() + geometry.widthChunks()) {
                state.loadedChunks.enqueue(position.x(), position.z());
                RingUltraServer.invalidate(world, position.x(), position.z());
            }
        }
    }

    private static int processLoadedCaptures(ServerLevel world, WorldState state,
                                            long start, int captured, int maximum) {
        int limit = state.job == null ? RingAtlasCaptureBudget.MAX_CHUNKS : state.job.requestLimit();
        // Bound stale-coordinate cleanup too; getChunkNow never loads or retains a neighbour.
        for (int examined = 0; examined < 64 && captured < maximum
                && RingAtlasCaptureBudget.allows(captured, limit, System.nanoTime() - start); examined++) {
            var position = state.loadedChunks.poll();
            if (position == null) break;
            LevelChunk chunk = world.getChunkSource().getChunkNow(position.x(), position.z());
            if (chunk == null) continue;
            captured++;
            capturePlayerChunk(world, state, chunk);
        }
        return captured;
    }

    private static void capturePlayerChunk(ServerLevel world, WorldState state, LevelChunk chunk) {
        boolean wasComplete = state.atlas.isComplete();
        CaptureResult result = captureChunk(world, chunk, state, false);
        if (wasComplete && result.changed()) state.revisionPending = true;
    }

    /** Stop/unload only: freeze admission first, then capture still-resident queued chunks. */
    private static void drainLoadedCaptures(ServerLevel world, WorldState state) {
        RingAtlasLoadedChunkQueue.Position position;
        while ((position = state.loadedChunks.poll()) != null) {
            LevelChunk chunk = world.getChunkSource().getChunkNow(position.x(), position.z());
            if (chunk != null) capturePlayerChunk(world, state, chunk);
        }
    }

    private static void drainBeforeStop(ServerLevel world, WorldState state) {
        ((RingAtlasLightBatch.Owner) world).ringworld$lightMailbox().drain(true);
        state.stopping = true;
        if (Boolean.getBoolean("ringworld.atlasCaptureTimings") && state.captureNanos > 0) logCaptureWindow(state);
        refreshPublishedLight(world, state, state.lightChunks.size());
        drainLoadedCaptures(world, state);
        state.recaptures.beginFinalDrain();
        while (state.recaptures.hasPending() || state.sideRefresh.hasPending()) processRecaptures(world, state);
        commitPendingRevision(state);
    }

    /** Queues one potentially surface-affecting block mutation without rescanning inline. */
    public static void blockChanged(ServerLevel world, BlockPos position) {
        if (world.dimension() != Level.OVERWORLD) return;
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state == null) return;
        RingTerrainAtlas atlas = state.atlas;
        RingAtlasSurfaceInvalidation.Cell cell = RingAtlasSurfaceInvalidation.cellFor(
                atlas.geometry(), atlas.sampleStep(), position.getX(), position.getZ()).orElse(null);
        if (cell == null || !atlas.hasCell(cell.column(), cell.row())) return;
        int storedHeight = atlas.cellHeight(cell.column(), cell.row());
        if (atlas.sampleStep() == 1 && position.getY() >= storedHeight - 96) {
            RingUltraServer.invalidate(world, cell.column() >> 4, (cell.row() + atlas.geometry().minWidthZ()) >> 4);
        }
        boolean reachesStoredSurface = RingAtlasSurfaceInvalidation.mayAffectSurface(position.getY(), storedHeight);
        // A new platform below foliage can create the first eligible span in a formerly
        // empty column. Check the bounded anchor even if there was no prior descriptor.
        int step = atlas.sampleStep();
        int sampleX = cell.column() * step + step / 2;
        int sampleZ = atlas.geometry().minWidthZ() + cell.row() * step + step / 2;
        boolean touchesLayer = (sampleX & sampleZ & 1) != 0 && position.getY() >= storedHeight - 48;
        if (!reachesStoredSurface && (touchesLayer || RingAtlasSurfaceInvalidation.mayAffectSide(position.getY(), storedHeight))) {
            state.recaptures.enqueue(cell);
        }
        // A support edit can change omission without touching the highest block.
        // Inspect only the current top here; defer the column scan to the bounded writer.
        boolean manufacturedTop = !reachesStoredSurface && RingAtlasSurfaceSampler.hasManufacturedTop(
                world.getChunkAt(position), position.getX() & 15, position.getZ() & 15);
        if (RingAtlasSurfaceInvalidation.mayAffectSurface(position.getY(), storedHeight, manufacturedTop)) {
            state.recaptures.enqueue(cell);
            state.sideRefresh.enqueueSideNeighbours(cell, atlas.rows());
        }
    }

    /** Vanilla publishes light after propagation. A neighbouring light change updates
     * only the light sample and never makes a stored terrain column unavailable. */
    public static void blockLightPublished(ServerLevel world, int chunkX, int chunkZ) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state == null || state.stopping) return;
        var geometry = state.atlas.geometry();
        if (chunkX >= 0 && chunkX < geometry.circumferenceChunks() && chunkZ >= geometry.minChunkZ()
                && chunkZ < geometry.minChunkZ() + geometry.widthChunks()) {
            state.lightChunks.enqueue(chunkX, chunkZ);
        }
    }

    private static void refreshPublishedLight(ServerLevel world, WorldState state, int budget) {
        for (int count = 0; count < budget; count++) {
            var next = state.lightChunks.poll();
            if (next == null) return;
            refreshChunkLight(world, state, next.x(), next.z());
        }
    }

    private static void refreshChunkLight(ServerLevel world, WorldState state, int chunkX, int chunkZ) {
        var atlas = state.atlas;
        int step = atlas.sampleStep();
        int endRow = atlas.firstSampleRowAt((chunkZ + 1) * 16);
        var engine = world.getChunkSource().getLightEngine();
        var published = engine.getLayerListener(LightLayer.BLOCK);
        LevelChunk chunk = world.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk != null && !chunk.isLightCorrect()) return;
        for (int row = atlas.firstSampleRowAt(chunkZ * 16); row < endRow; row++) {
            int z = atlas.geometry().minWidthZ() + row * step + step / 2;
            for (int x = chunkX * 16 + step / 2; x < (chunkX + 1) * 16; x += step) {
                int column = x / step;
                if (!atlas.hasCell(column, row)) continue;
                BlockPos surface = new BlockPos(x, atlas.cellHeight(column, row) - 1, z);
                BlockPos above = surface.above();
                // Unloading removes light storage. Missing data gives no new observation.
                if (published.getDataLayerData(SectionPos.of(surface)) == null
                        || published.getDataLayerData(SectionPos.of(above)) == null) continue;
                int emitted = chunk == null ? 0 : chunk.getBlockState(surface).getLightEmission();
                int light = exposedBlockLight(emitted, published.getLightValue(surface), published.getLightValue(above));
                if (atlas.updateCellLight(column, row, light)) {
                    state.checkpoints.changedCell(column, row, atlas.columns());
                    state.dirtyTiles.publishCell(column, row);
                    state.revisionPending = true;
                }
            }
        }
    }

    /** Atomically transfers changed tile coordinates to the Fabric streamer. */
    public static Set<TileCoordinate> drainDirtyTiles(ServerLevel world) {
        requireServerThread(world);
        WorldState state = requireState(world);
        return state.dirtyTiles.drain();
    }

    /** Lets the adapter retain a finished client stream until final tiles reach its queue. */
    public static boolean hasPendingDirtyTiles(ServerLevel world) {
        return requireState(world).dirtyTiles.hasPending();
    }

    static String recolour(ServerLevel world) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state == null || state.stopping) return "terrain atlas unavailable";
        if (state.recolour == null || state.recolour.complete())
            state.recolour = new RingAtlasRecolour(world, state.atlas.geometry());
        return state.recolour.status();
    }

    public static String status(ServerLevel world) {
        WorldState state = WORLDS.get(world);
        if (state == null) return "terrain atlas unavailable";
        AtlasPregenerationProgress progress = state.job == null
                ? idleProgress(state) : state.job.progress();
        String rate = progress.cellsPerSecond() > 0.01
                ? ", " + String.format(java.util.Locale.ROOT, "%.0f", progress.cellsPerSecond())
                + " cells/s" + progress.eta().map(value -> ", ETA " + formatDuration(value.toSeconds())).orElse("")
                : "";
        return progress.presentCells() + "/" + progress.totalCells() + " cells ("
                + percent(state.atlas.completion()) + "%), generation "
                + progress.state().name().toLowerCase(java.util.Locale.ROOT) + rate
                + (state.job == null ? "" : ", requests " + state.job.requestLimit()
                + (state.job.adaptive.automatic() ? " (auto)" : " (fixed)"))
                + (state.recolour == null ? "" : ", " + state.recolour.status());
    }

    /** Session-only server-thread override, including future jobs in this world. Zero restores auto. */
    public static boolean setChunkGenerationRate(ServerLevel world, Integer rate) {
        requireServerThread(world);
        if (rate != null && rate != 0 && rate != 1 && rate != 2 && rate != 4 && rate != 8)
            throw new IllegalArgumentException("Use auto, 1, 2, 4 or 8");
        WorldState state = WORLDS.get(world);
        if (state == null || state.stopping) return false;
        if (rate != null) {
            state.requestLimitOverride = rate;
            state.hasFrameFeedback = false;
            if (state.job != null) state.job.setRequestLimit(rate);
        }
        return true;
    }

    public static String chunkGenerationRate(ServerLevel world) {
        WorldState state = requireState(world);
        if (state.job != null) return (state.job.adaptive.automatic() ? "auto" : "fixed")
                + ", " + state.job.requestLimit() + " concurrent requests, up to "
                + Math.min(RingAtlasCaptureBudget.MAX_CHUNKS, state.job.requestLimit()) + " captures/tick (2 ms budget)";
        int rate = state.requestLimitOverride == null
                ? (AtlasPregenerationOptions.isAdaptiveConcurrency(System.getProperty(
                        AtlasPregenerationOptions.CONCURRENCY_PROPERTY)) ? 0
                        : AtlasPregenerationOptions.backgroundDefaults().maxInFlightChunks())
                : state.requestLimitOverride;
        int limit = rate == 0 ? 4 : rate;
        return (rate == 0 ? "auto" : "fixed") + ", " + limit + " concurrent requests, up to "
                + Math.min(RingAtlasCaptureBudget.MAX_CHUNKS, limit) + " captures/tick (2 ms budget)";
    }

    private static AtlasPregenerationProgress idleProgress(WorldState state) {
        long chunks = RingAtlasPregenerationCursor.checkedTotalChunks(
                state.atlas.geometry().circumferenceChunks(), state.atlas.geometry().widthChunks());
        return AtlasPregenerationProgress.snapshot(AtlasPregenerationState.IDLE, 0, chunks,
                state.atlas.presentCount(), state.atlas.presentCount(), state.atlas.cellCount(),
                Duration.ZERO, Optional.empty());
    }

    private static int consumeFuture(ServerLevel world, WorldState state, long start, int captured) {
        Job job = state.job;
        if (job == null) return captured;
        // Cancellation/failure must not resolve results or capture new data.
        if (job.cancelRequested || job.state.isTerminal()) {
            job.releaseOutstandingRequest(true);
            return captured;
        }
        // Keep only the already-owned requests while the storage queue catches up.
        // Dropping the whole batch here evicts its generation neighbourhood and
        // immediately reloading it produces more partial saves. Always drain pause,
        // terminal, cancellation and stop paths regardless of storage pressure.
        if (RingAtlasPregenerationSchedulingPolicy.mayHoldForStorage(job.state, state.stopping,
                state.atlas.isComplete()) && job.waitForWrites()) return captured;
        while (!job.state.isTerminal() && !job.cancelRequested) {
            var ready = job.requests.nextCompleted();
            if (ready == null) break;
            var selected = ready.selection.selected();
            // A load callback may already have sampled this selected chunk. Acknowledge
            // its ready lease without spending the capture budget on the same data again.
            boolean needsCapture = !state.atlas.isChunkPresent(selected.chunkX(), selected.chunkRow())
                    || state.loadedChunks.contains(selected.chunkX(), selected.chunkZ());
            if (needsCapture && !RingAtlasCaptureBudget.allows(captured, job.requestLimit(), System.nanoTime() - start)) break;
            try {
                LevelChunk chunk = ready.request.joinResult();
                if (chunk == null || !ready.selection.accepts(chunk.getPos().x(), chunk.getPos().z())) {
                    throw new IllegalStateException("pregeneration returned unexpected chunk for " + ready.selection.selected());
                }
                CaptureResult result = new CaptureResult(true, false);
                if (needsCapture) {
                    captured++;
                    result = captureChunk(world, chunk, state, false);
                    state.loadedChunks.remove(chunk.getPos().x(), chunk.getPos().z());
                }
                if (!result.valid() || !state.atlas.isChunkPresent(selected.chunkX(), selected.chunkRow())) {
                    throw new IllegalStateException("pregeneration did not capture selected chunk " + selected);
                }
                job.completedChunks++;
                ready.selection.captured();
                job.lastError = Optional.empty();
                if (job.completedChunks % 100 == 0 || state.atlas.isComplete()) {
                    RingWorldMod.LOGGER.info("RingWorld terrain atlas progress: {}", status(world));
                }
            } catch (RuntimeException failure) {
                job.recordFailure(ready, failure);
            } finally {
                ready.processed = true;
            }
        }
        for (var slot : job.requests.slots) {
            if (!slot.processed) continue;
            try { job.requests.release(slot, false, 1); }
            catch (RuntimeException failure) {
                job.fail(new IllegalStateException("could not release RingWorld atlas chunk ticket", failure));
            }
        }
        return captured;
    }

    private static void recordCaptureTimings(WorldState state, int additional, long elapsed) {
        state.captureChunks += additional;
        state.maxCaptureChunks = Math.max(state.maxCaptureChunks, state.captureBudget.captured());
        state.captureNanos += elapsed;
        state.maxCaptureNanos = Math.max(state.maxCaptureNanos, state.captureBudget.spent());
    }

    private static long unloadPressure(ServerLevel world) {
        return world.getChunkSource().chunkMap instanceof RingChunkMaintenanceBudget.WritePressure count
                ? count.ringworld$unloadPressure() : 0;
    }

    private static int activeChunkWrites(ServerLevel world) {
        return world.getChunkSource().chunkMap instanceof RingChunkMaintenanceBudget.WritePressure count
                ? count.ringworld$activeWrites() : 0;
    }

    private static void logCaptureTimings(ServerLevel world, WorldState state) {
        int activeWrites = activeChunkWrites(world);
        state.maxActiveWrites = Math.max(state.maxActiveWrites, activeWrites);
        long backlog = unloadPressure(world);
        state.lastUnloadPressure = backlog;
        state.peakUnloadPressure = Math.max(state.peakUnloadPressure, backlog);
        if (!RingChunkMaintenanceBudget.canPregenerate(activeWrites, backlog)) state.writePressureTicks++;
        long[] times = world.getServer().getTickTimesNanos();
        int previous = Math.floorMod(world.getServer().getTickCount() - 1, times.length);
        state.maxObservedTickNanos = Math.max(state.maxObservedTickNanos, times[previous]);
        if (times[previous] >= 100_000_000L) RingWorldMod.LOGGER.info(
                "RingWorld slow server tick tick={} durationMs={} pendingLoadedChunks={}",
                world.getServer().getTickCount() - 1, times[previous] / 1e6, state.loadedChunks.size());
        if (state.ticks % 200 == 0) logCaptureWindow(state);
    }

    private static void logCaptureWindow(WorldState state) {
        RingWorldMod.LOGGER.info("RingWorld Atlas capture window chunks={} ownerTotalMs={} ownerMaxMs={} observedTickMaxMs={} target={} maxChunksPerTick={} pendingLoadedChunks={} "
                        + "idleCaptures={} idleMaxMs={} idleOverruns={} maxActiveWrites={} writePressureTicks={} lastUnloadPressure={} peakUnloadPressure={}",
                state.captureChunks, state.captureNanos / 1e6, state.maxCaptureNanos / 1e6,
                state.maxObservedTickNanos / 1e6, state.job == null ? 0 : state.job.requestLimit(),
                state.maxCaptureChunks, state.loadedChunks.size(), state.idleCaptures, state.maxIdleNanos / 1e6, state.idleOverruns,
                state.maxActiveWrites, state.writePressureTicks, state.lastUnloadPressure, state.peakUnloadPressure);
        state.peakUnloadPressure = 0;
        state.maxActiveWrites = state.writePressureTicks = 0;
        state.idleCaptures = state.idleOverruns = 0;
        state.maxIdleNanos = 0;
        state.captureChunks = 0;
        state.maxCaptureChunks = 0;
        state.captureNanos = state.maxCaptureNanos = state.maxObservedTickNanos = 0;
    }

    // MinecraftServer.execute may run inline on the submitting worker during stop.
    // Preview, frame and job controls are optional once the owner starts shutdown.
    static void enqueueWhileRunning(MinecraftServer server, Runnable action) {
        enqueueWhileRunning(server, server::isRunning, action);
    }

    static <T extends Runnable> void enqueueWhileRunning(
            TaskScheduler<T> owner, BooleanSupplier running, Runnable action) {
        if (!running.getAsBoolean()) return;
        owner.schedule(owner.wrapRunnable(() -> {
            if (running.getAsBoolean()) action.run();
        }));
    }

    /** Local integrated-client feedback only; no remote-player packets or world access off-thread. */
    public static void reportLocalFrameRate(MinecraftServer server, int fps, int target) {
        if (fps <= 0 || target <= 0) return;
        long sampledAt = System.nanoTime();
        Runnable update = () -> {
            WorldState state = WORLDS.get(server.overworld());
            if (state == null || state.stopping || state.job == null || !state.job.adaptive.automatic()) return;
            if (System.nanoTime() - sampledAt > 3_000_000_000L) return;
            state.localFps = fps;
            state.localFrameTarget = Math.min(60, target);
            state.frameFeedbackNanos = sampledAt;
            state.hasFrameFeedback = true;
        };
        if (server.isSameThread()) update.run();
        else enqueueWhileRunning(server, update);
    }

    static int inFlightChunks(ServerLevel world) {
        Job job = requireState(world).job;
        return job == null ? 0 : job.requests.inFlight();
    }

    static int maxInFlightChunks(ServerLevel world) {
        Job job = requireState(world).job;
        return job == null ? 0 : job.requestLimit();
    }

    private static CaptureResult captureChunk(ServerLevel world, ChunkAccess chunk, WorldState state, boolean coloursOnly) {
        RingTerrainAtlas atlas = state.atlas;
        int chunkX = chunk.getPos().x();
        int chunkZ = chunk.getPos().z();
        int minChunkZ = atlas.geometry().minChunkZ();
        int chunksAlong = atlas.geometry().circumferenceChunks();
        int chunksAcross = atlas.geometry().widthChunks();
        if (chunkX < 0 || chunkX >= chunksAlong || chunkZ < minChunkZ || chunkZ >= minChunkZ + chunksAcross) {
            return CaptureResult.OUTSIDE;
        }
        // Detached FULL chunks carry their saved biome palette. Vanilla resolves its fuzzy
        // quart coordinates first. At the chunk edge the normal non-loading resolver wins.
        var waterBiomes = RingAtlasColours.waterBiomes(world, chunk, chunkX, chunkZ, coloursOnly);
        var sampler = new RingAtlasSurfaceSampler(chunk);
        boolean changed = false;
        int step = atlas.sampleStep();
        int minBlockZ = chunk.getPos().getMinBlockZ();
        int endRow = atlas.firstSampleRowAt(minBlockZ + 16);
        for (int row = atlas.firstSampleRowAt(minBlockZ); row < endRow; row++) {
            int blockZ = atlas.geometry().minWidthZ() + row * step + step / 2;
            int localZ = blockZ - minBlockZ;
            for (int localX = step / 2; localX < 16; localX += step) {
                BlockPos surface = sampler.select(localX, localZ);
                int blockX = surface.getX();
                int surfaceY = surface.getY();
                BlockState surfaceState = sampler.selectedState();
                int atlasX = blockX / step;
                int water = surfaceState.getFluidState().is(FluidTags.WATER) ? 15 : 0;
                // Only recolour samples whose saved surface and material coverage still agree.
                if (coloursOnly && (!atlas.hasCell(atlasX, row) || atlas.cellHeight(atlasX, row) != surfaceY + 1
                        || surfaceState.isAir() || atlas.cellWaterCoverage(atlasX, row) != water)) continue;
                int color = state.colours.surface(world, chunk, surface, surfaceState, waterBiomes);
                int blockLight = coloursOnly ? atlas.cellBlockLight(atlasX, row) : surfaceBlockLight(world, surface, surfaceState);
                if (atlas.putCell(atlasX, row, surfaceY + 1, color, blockLight,
                        sideColor(state.colours, world, chunk, surface, surfaceState, color, atlas),
                        water, sampler.layer())) {
                    changed = true;
                    if (coloursOnly) state.revisionPending = true;
                    state.checkpoints.changedCell(atlasX, row, atlas.columns());
                    state.dirtyTiles.publishCell(atlasX, row);
                }
            }
            if (!coloursOnly) {
                int first = row * atlas.columns() + chunk.getPos().getMinBlockX() / step;
                state.recaptures.capturedRange(first, 16 / step);
                state.sideRefresh.capturedRange(first, 16 / step);
            }
        }
        if (changed) {
            state.checkpoints.markDirty();
            if (state.job != null) state.job.refreshProgress();
        }
        return new CaptureResult(true, changed);
    }

    /** Bounded side sampling; never requests neighbouring chunks. */
    private static int sideColor(RingAtlasColours colours, ServerLevel world, ChunkAccess chunk, BlockPos surface,
                                 BlockState top, int topColor, RingTerrainAtlas atlas) {
        int step = atlas.sampleStep();
        if (top.is(BlockTags.LEAVES) || top.is(BlockTags.LOGS) || !top.getFluidState().isEmpty())
            return topColor;
        int red = 0, green = 0, blue = 0, count = 0;
        for (int direction = 0; direction < 4; direction++) {
            int nx = surface.getX() + (direction == 0 ? step : direction == 1 ? -step : 0);
            int nz = surface.getZ() + (direction == 2 ? step : direction == 3 ? -step : 0);
            int neighbourY;
            if ((nx >> 4) == chunk.getPos().x() && (nz >> 4) == chunk.getPos().z()) {
                neighbourY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, nx & 15, nz & 15);
            } else {
                if (nz < atlas.geometry().minWidthZ() || nz > atlas.geometry().maxWidthZ()) continue;
                int wrappedX = atlas.geometry().wrapBlockX(nx);
                int col = wrappedX / step, row = (nz - atlas.geometry().minWidthZ()) / step;
                if (atlas.hasCell(col, row)) {
                    neighbourY = atlas.cellHeight(col, row) - 1;
                } else {
                    LevelChunk resident = world.getChunkSource().getChunkNow(wrappedX >> 4, nz >> 4);
                    if (resident == null) continue;
                    neighbourY = resident.getHeight(Heightmap.Types.WORLD_SURFACE, wrappedX & 15, nz & 15);
                }
            }
            if (surface.getY() - neighbourY < 4) continue;
            int y = surface.getY() - Math.min(RingAtlasSurfaceInvalidation.MAX_SIDE_DEPTH, Math.max(2, (surface.getY() - neighbourY) / 2));
            BlockPos side = new BlockPos(surface.getX(), y, surface.getZ());
            BlockState material = chunk.getBlockState(side);
            if (material.isAir() || !material.getFluidState().isEmpty()) continue;
            int color = colours.surface(world, chunk, side, material);
            red += color >> 16 & 255; green += color >> 8 & 255; blue += color & 255; count++;
        }
        if (count > 0) return (red / count) << 16 | (green / count) << 8 | blue / count;
        // At a chunk boundary or inside a plateau, a bounded subsurface sample
        // supplies the column material without loading neighbours just for LOD.
        BlockPos below = surface.below(8);
        BlockState material = chunk.getBlockState(below);
        return material.isAir() || !material.getFluidState().isEmpty()
                ? topColor : colours.surface(world, chunk, below, material);
    }

    /** Both normal saves and unload saves supply the actual owner here. Only
     * acknowledge exact dirty cells after sampling that completed chunk. */
    public static void captureSavingChunk(ServerLevel world, ChunkAccess saving) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        LevelChunk chunk = saving instanceof ImposterProtoChunk wrapper ? wrapper.getWrapped()
                : saving instanceof LevelChunk full ? full : null;
        if (state == null || state.stopping || chunk == null) return;
        RingUltraServer.beforeSave(world, chunk);
        if (!state.recaptures.hasOutstanding()) return;
        var atlas = state.atlas;
        var pos = chunk.getPos();
        if (pos.x() < 0 || pos.x() >= atlas.geometry().circumferenceChunks()
                || pos.z() < atlas.geometry().minChunkZ() || pos.z() > atlas.geometry().maxChunkZ()) return;
        int column = pos.getMinBlockX() / atlas.sampleStep();
        int endRow = atlas.firstSampleRowAt(pos.getMinBlockZ() + 16);
        for (int row = atlas.firstSampleRowAt(pos.getMinBlockZ()); row < endRow; row++) {
            int start = row * atlas.columns() + column;
            state.recaptures.captureOutstandingRange(start, 16 / atlas.sampleStep(), index ->
                    sampleEditedCell(world, state, chunk, new RingAtlasSurfaceInvalidation.Cell(
                            index % atlas.columns(), index / atlas.columns())));
        }
    }

    /** A demoted holder can still own the completed LevelChunk in its lighting
     * view. Never request a ticket or sample an unfinished generation chunk. */
    static LevelChunk residentEditedChunk(ServerLevel world, int x, int z) {
        var source = world.getChunkSource();
        LevelChunk full = source.getChunkNow(x, z);
        if (full != null) return full;
        var retained = source.getChunkForLighting(x, z);
        if (retained instanceof ImposterProtoChunk wrapper) return wrapper.getWrapped();
        return retained instanceof LevelChunk chunk ? chunk : null;
    }

    private static void processRecaptures(ServerLevel world, WorldState state) {
        RingTerrainAtlas atlas = state.atlas;
        boolean changed = false;
        var direct = state.recaptures.drain(RECAPTURE_CELLS_PER_TICK);
        for (RingAtlasSurfaceInvalidation.Cell cell : direct) {
            int blockX = cell.column() * atlas.sampleStep() + atlas.sampleStep() / 2;
            int blockZ = atlas.geometry().minWidthZ()
                    + cell.row() * atlas.sampleStep() + atlas.sampleStep() / 2;
            LevelChunk chunk = residentEditedChunk(world, blockX >> 4, blockZ >> 4);
            if (chunk == null) {
                if (state.stopping) {
                    // The chunk may already have been evicted. Its missing sample is the
                    // durable retry marker used by both pregeneration and player loads.
                    if (atlas.invalidateCell(cell.column(), cell.row())) {
                        state.checkpoints.changedCell(cell.column(), cell.row(), atlas.columns());
                        changed = true;
                    }
                } else {
                    state.recaptures.defer(cell);
                }
                continue;
            }
            sampleEditedCell(world, state, chunk, cell);
        }
        // A changed height can expose the side material of an adjacent stored face.
        // An unavailable neighbour keeps its material until its next ordinary full chunk capture.
        int remaining = RECAPTURE_CELLS_PER_TICK - direct.size();
        if (remaining > 0 && state.sideRefresh.hasPending()) {
            for (var cell : state.sideRefresh.drain(remaining)) {
                if (!atlas.hasCell(cell.column(), cell.row())) continue;
                int x = cell.column() * atlas.sampleStep() + atlas.sampleStep() / 2;
                int z = atlas.geometry().minWidthZ() + cell.row() * atlas.sampleStep() + atlas.sampleStep() / 2;
                LevelChunk chunk = residentEditedChunk(world, x >> 4, z >> 4);
                if (chunk != null) sampleEditedCell(world, state, chunk, cell);
            }
        }
        if (changed) state.revisionPending = true;
    }

    private static void sampleEditedCell(ServerLevel world, WorldState state, LevelChunk chunk,
                                         RingAtlasSurfaceInvalidation.Cell cell) {
        var atlas = state.atlas;
        int blockX = cell.column() * atlas.sampleStep() + atlas.sampleStep() / 2;
        int blockZ = atlas.geometry().minWidthZ() + cell.row() * atlas.sampleStep() + atlas.sampleStep() / 2;
        int localX = Math.floorMod(blockX, 16);
        int localZ = Math.floorMod(blockZ, 16);
        var sampler = new RingAtlasSurfaceSampler(chunk);
        BlockPos surface = sampler.select(localX, localZ);
        int surfaceY = surface.getY();
        BlockState surfaceState = sampler.selectedState();
        int color = state.colours.surface(world, chunk, surface, surfaceState);
        int blockLight = surfaceBlockLight(world, surface, surfaceState);
        if (atlas.putCell(cell.column(), cell.row(), surfaceY + 1, color, blockLight,
                    sideColor(state.colours, world, chunk, surface, surfaceState, color, atlas),
                    surfaceState.getFluidState().is(FluidTags.WATER) ? 15 : 0, sampler.layer())) {
            state.revisionPending = true;
            state.checkpoints.changedCell(cell.column(), cell.row(), atlas.columns());
            state.dirtyTiles.publishCell(cell.column(), cell.row());
        }
        state.sideRefresh.capturedInteriorSides(cell, localX, localZ, atlas.sampleStep());
    }

    private static void commitPendingRevision(WorldState state) {
        if (!state.revisionPending) return;
        state.revisionPending = false;
        state.atlas.advanceRevision();
        state.checkpoints.markDirty();
        if (state.job != null) state.job.refreshProgress();
    }

    private static int surfaceBlockLight(ServerLevel world, BlockPos surface, BlockState state) {
        return exposedBlockLight(state.getLightEmission(), world.getBrightness(LightLayer.BLOCK, surface),
                world.getBrightness(LightLayer.BLOCK, surface.above()));
    }

    static int exposedBlockLight(int emission, int surfaceLight, int lightAbove) {
        return Math.max(emission, Math.max(surfaceLight, lightAbove));
    }

    private static void pollCheckpoint(WorldState state) {
        try {
            RingAtlasCheckpointWriter.Result result = state.checkpoints.poll();
            if (result != null && Boolean.getBoolean("ringworld.atlasSaveTimings")) {
                RingWorldMod.LOGGER.info("RingWorld Atlas checkpoint cells={} snapshotMs={} writeMs={} verifyMs={} maxCopyTickMs={}",
                        result.cells(), result.snapshotNanos() / 1e6, result.writeNanos() / 1e6,
                        result.verificationNanos() / 1e6, result.maxCopyStepNanos() / 1e6);
            }
        } catch (java.util.concurrent.CompletionException exception) {
            RingWorldMod.LOGGER.error("Could not save RingWorld terrain atlas " + state.path, exception);
        }
    }

    /** Blocking drain is reserved for server stop/world unload, never a gameplay tick. */
    private static boolean flushCheckpoint(WorldState state) {
        commitPendingRevision(state);
        try {
            state.checkpoints.awaitActive(state.atlas);
            pollCheckpoint(state);
            state.checkpoints.request(state.atlas, false);
            state.checkpoints.awaitActive(state.atlas);
            pollCheckpoint(state);
            return !state.checkpoints.dirty();
        } catch (java.util.concurrent.CompletionException exception) {
            RingWorldMod.LOGGER.error("Could not flush RingWorld terrain atlas " + state.path, exception);
            return false;
        }
    }

    static Path cachePath(ServerLevel world) { return cachePath(RingWorldStorageAccess.dimensionPath(world)); }
    static Path cachePath(Path dimensionPath) { return dimensionPath.resolve("data").resolve(CACHE_DIRECTORY).resolve(CACHE_FILE); }
    static Path legacyCachePath(ServerLevel world) { return legacyCachePath(world.getServer().getWorldPath(LevelResource.ROOT)); }
    static Path legacyCachePath(Path worldRoot) { return worldRoot.resolve("data").resolve(LEGACY_CACHE_FILE); }

    private static void requireOverworld(ServerLevel world) {
        if (world.dimension() != Level.OVERWORLD) throw new IllegalArgumentException("atlas pregeneration is Overworld-only");
    }
    private static void requireServerThread(ServerLevel world) {
        if (!world.getServer().isSameThread()) {
            throw new IllegalStateException("RingWorld atlas service mutations must run on the server thread");
        }
    }
    private static void requireSupportedPolicy(AtlasPregenerationOptions options) {
        if (options.maxInFlightChunks() > RingAtlasPregenerationBatch.MAX_REQUESTS
                || options.pendingTaskSoftLimit() != AtlasPregenerationOptions.DEFAULT_PENDING_TASK_SOFT_LIMIT
                || options.checkpointIntervalChunks() != AtlasPregenerationOptions.DEFAULT_CHECKPOINT_INTERVAL_CHUNKS
                || options.progressIntervalTicks() != AtlasPregenerationOptions.DEFAULT_PROGRESS_INTERVAL_TICKS) {
            throw new IllegalArgumentException("RingWorld supports 1..8 Atlas requests with the default queue, checkpoint and progress policy");
        }
        // stopServerWhenComplete is an adapter intent. This service still owns
        // only atlas scheduling/capture/save/verification; a platform
        // coordinator performs world save, report write, and process halt.
    }
    private static WorldState requireState(ServerLevel world) {
        WorldState state = WORLDS.get(world);
        if (state == null) throw new IllegalStateException("RingWorld terrain atlas is unavailable");
        return state;
    }

    /** Checkpoints an interrupted headless run without waiting on its future. */
    public static void interruptForServerStop(ServerLevel world) {
        requireServerThread(world);
        WorldState state = WORLDS.get(world);
        if (state == null) return;
        // NeoForge may deliver further CHUNK_LOAD callbacks while Minecraft
        // drains its final save. Freeze captures before checkpoint/report so
        // their durable cell counts cannot change underneath the stop result.
        drainBeforeStop(world, state);
        if (state.job == null) return;
        // Shutdown is not a normal completed-request consumption tick. The
        // chunk source may already be tearing down, so discard the lease and
        // checkpoint only cells captured from still-resident authoritative chunks.
        // The still-selected cursor chunk is therefore retried after resume.
        state.job.cancelForUnload();
    }
    private static String percent(double completion) { return String.format(java.util.Locale.ROOT, "%.1f", completion * 100.0); }
    private static String formatDuration(long seconds) {
        if (seconds < 60L) return seconds + "s";
        long minutes = seconds / 60L;
        return minutes < 60L ? minutes + "m" + seconds % 60L + "s" : minutes / 60L + "h" + minutes % 60L + "m";
    }
    private static void logLoad(RingTerrainAtlas.StorageStatus status, Path path, Path legacy, RingTerrainAtlas atlas) {
        switch (status) {
            case CURRENT -> RingWorldMod.LOGGER.info("Loaded RingWorld terrain atlas {} ({}/{} cells, {}%)", path, atlas.presentCount(), atlas.cellCount(), percent(atlas.completion()));
            case MIGRATED_LEGACY -> RingWorldMod.LOGGER.info("Migrated legacy RingWorld terrain atlas from {} to {} ({}/{} cells, {}%)", legacy, path, atlas.presentCount(), atlas.cellCount(), percent(atlas.completion()));
            case INVALID_CURRENT -> RingWorldMod.LOGGER.warn("Ignoring invalid RingWorld terrain atlas {}; rebuilding without legacy fallback", path);
            case INVALID_LEGACY -> RingWorldMod.LOGGER.warn("Legacy RingWorld terrain atlas {} failed geometry/world-hash validation; rebuilding", legacy);
            case FRESH -> RingWorldMod.LOGGER.info("Creating fresh RingWorld terrain atlas {}", path);
        }
    }

    public record TileCoordinate(int x, int z) {
        public TileCoordinate {
            if (x < 0 || z < 0) throw new IllegalArgumentException("negative atlas tile");
        }
    }

    private record CaptureResult(boolean valid, boolean changed) {
        private static final CaptureResult OUTSIDE = new CaptureResult(false, false);
    }

    private static final class WorldState {
        private final RingTerrainAtlas atlas;
        private final Path path;
        private final RingAtlasDirtyTileQueue dirtyTiles = new RingAtlasDirtyTileQueue();
        private RingAtlasRecolour recolour;
        private final RingAtlasColours colours = new RingAtlasColours();
        private final RingAtlasRecaptureQueue recaptures;
        private final RingAtlasRecaptureQueue sideRefresh;
        private final RingAtlasLoadedChunkQueue loadedChunks = new RingAtlasLoadedChunkQueue();
        private final RingAtlasLoadedChunkQueue lightChunks = new RingAtlasLoadedChunkQueue();
        private final RingAtlasCheckpointWriter checkpoints;
        private final RingAtlasCheckpointProbe probe;
        private boolean stopping;
        private boolean hasFrameFeedback;
        private double localFps;
        private double localFrameTarget;
        private long frameFeedbackNanos;
        private Integer requestLimitOverride;
        private boolean revisionPending;
        private long ticks;
        private final RingAtlasCaptureBudget captureBudget = new RingAtlasCaptureBudget();
        private long lastUnloadPressure;
        private long peakUnloadPressure;
        private int maxActiveWrites;
        private int writePressureTicks;
        private int idleCaptures;
        private int idleOverruns;
        private long maxIdleNanos;
        private int captureChunks;
        private int maxCaptureChunks;
        private long captureNanos;
        private long maxCaptureNanos;
        private long maxObservedTickNanos;
        private Job job;
        private WorldState(RingTerrainAtlas atlas, Path path, boolean dirty) {
            this.atlas = atlas;
            this.path = path;
            this.recaptures = new RingAtlasRecaptureQueue(atlas.columns());
            this.sideRefresh = new RingAtlasRecaptureQueue(atlas.columns());
            this.checkpoints = new RingAtlasCheckpointWriter(path, dirty);
            this.probe = Boolean.getBoolean("ringworld.atlasCheckpointProbe") ? new RingAtlasCheckpointProbe(path) : null;
        }
    }

    private static final class Job implements AtlasPregenerationHandle {
        private static final int MAX_RETRIES = 3;
        private final ServerLevel world;
        private final WorldState owner;
        private final AtlasPregenerationOptions options;
        private final RingAtlasPregenerationBatch<LevelChunk> requests;
        private final RingAtlasAdaptiveConcurrency adaptive;
        private int nextAdmissionSlot;
        private final CompletableFuture<AtlasPregenerationResult> completion = new CompletableFuture<>();
        private final ArrayDeque<AtlasPregenerationListener> listeners = new ArrayDeque<>();
        private AtlasPregenerationState state = AtlasPregenerationState.IDLE;
        private long completedChunks;
        private final long startedNanos = System.nanoTime();
        private long rateElapsedNanos;
        private long rateStartedNanos = startedNanos;
        private int startingPresentCells;
        private Optional<String> lastError = Optional.empty();
        private boolean cancelRequested;
        private String cancellationReason;
        private CompletableFuture<RingAtlasCheckpointWriter.Result> finalCheckpoint;
        private volatile AtlasPregenerationProgress published;

        private Job(ServerLevel world, WorldState owner, AtlasPregenerationOptions options,
                    AtlasPregenerationListener listener) {
            this.world = world;
            this.owner = owner;
            this.options = options;
            this.adaptive = new RingAtlasAdaptiveConcurrency();
            if (owner.requestLimitOverride != null) setRequestLimit(owner.requestLimitOverride);
            else if (options.maxInFlightChunks() != RingAtlasAdaptiveConcurrency.MAX_REQUESTS
                    || !AtlasPregenerationOptions.isAdaptiveConcurrency(System.getProperty(
                            AtlasPregenerationOptions.CONCURRENCY_PROPERTY))) adaptive.setFixed(options.maxInFlightChunks());
            // A serial benchmark starts in canonical order. Reserve all slots once
            // so changing the rate never replaces a cursor or a live lease.
            this.requests = requestLimit() == 1
                    ? new RingAtlasPregenerationBatch<>(owner.atlas, RingAtlasPregenerationBatch.MAX_REQUESTS)
                    : new RingAtlasPregenerationBatch<>(RingAtlasPregenerationCursor.nearby(owner.atlas),
                            RingAtlasPregenerationBatch.MAX_REQUESTS);
            this.startingPresentCells = owner.atlas.presentCount();
            addListener(listener);
            this.published = snapshot();
        }

        @Override public AtlasPregenerationProgress progress() { return published; }
        private AtlasPregenerationProgress snapshot() {
            long elapsed = rateElapsedNanos;
            if (state == AtlasPregenerationState.RUNNING) elapsed += Math.max(0L, System.nanoTime() - rateStartedNanos);
            int present = owner.atlas.presentCount();
            // Shutdown can invalidate dirty samples in chunks that already unloaded.
            return AtlasPregenerationProgress.snapshot(state, completedChunks, requests.totalChunks,
                    Math.min(startingPresentCells, present), present, owner.atlas.cellCount(),
                    Duration.ofNanos(elapsed), lastError);
        }
        @Override public void pause() { enqueue(this::pauseOnServerThread); }
        @Override public void resume() { enqueue(this::resumeOnServerThread); }
        @Override public void cancel() { enqueue(this::requestCancelOnServerThread); }
        @Override public CompletableFuture<AtlasPregenerationResult> completion() { return completion; }

        private void addListener(AtlasPregenerationListener listener) { listeners.add(listener); }
        private void enqueue(Runnable action) {
            if (world.getServer().isSameThread()) action.run();
            else enqueueWhileRunning(world.getServer(), action);
        }
        private void pauseOnServerThread() {
            if (state == AtlasPregenerationState.RUNNING) transition(AtlasPregenerationState.PAUSED);
        }
        private void resumeOnServerThread() {
            if (state == AtlasPregenerationState.PAUSED) transition(AtlasPregenerationState.RUNNING);
        }
        private void requestCancelOnServerThread() {
            if (!state.isTerminal()) cancelRequested = true;
        }
        private void tick() {
            if (cancelRequested) {
                cancelRequested = false;
                if (state.isTerminal()) return;
                cancelNow("cancelled");
                return;
            }
            if (state == AtlasPregenerationState.SAVING || cancellationReason != null) {
                finishCheckpoint();
                return;
            }
            if (!RingAtlasPregenerationSchedulingPolicy.maySchedule(state)) return;
            if (owner.atlas.isComplete()) {
                // Chunk-load callbacks can finish the Atlas before futures are consumed.
                if (requests.inFlight() == 0) finish();
                return;
            }
            admitRequests(false);
            if (!requests.hasWork() && state == AtlasPregenerationState.RUNNING) {
                // Exhausting the cursor alone must never publish a partial Atlas as COMPLETE.
                fail(new IllegalStateException("Atlas cursor exhausted with missing cells"));
            }
        }

        private boolean waitForWrites() {
            return !RingChunkMaintenanceBudget.canPregenerate(activeChunkWrites(world), unloadPressure(world));
        }

        private void admitRequests(boolean duringWait) {
            int admissionStart = nextAdmissionSlot;
            for (int offset = 0; offset < requests.slots.size(); offset++) {
                var slot = requests.slots.get((admissionStart + offset) % requests.slots.size());
                if (state != AtlasPregenerationState.RUNNING || cancelRequested || owner.stopping
                        || requests.inFlight() >= requestLimit()) break;
                // The first ticket can enqueue server work itself. Check for an empty server
                // queue once at entry, then keep the usual per-ticket chunk backlog gate below.
                if (duringWait && world.getServer().getNextTickTime() - Util.getNanos()
                        < RingAtlasCaptureBudget.IDLE_RESERVE) break;
                if (slot.request != null || !slot.selection.mayRetryAt(owner.ticks)) continue;
                // Recheck between starts so one batch cannot ignore player-queue backpressure.
                if (world.getChunkSource().getPendingTasksCount() >= options.pendingTaskSoftLimit()
                        || waitForWrites()) break;
                var selected = slot.selection.select().orElse(null);
                if (selected == null) continue;
                try {
                    // Do not call getChunkFuture: it managedBlocks the owning server thread.
                    ChunkPos position = new ChunkPos(selected.chunkX(), selected.chunkZ());
                    TicketType ticket = atlasLoadingTicket();
                    slot.request = RingAtlasChunkRequest.start(
                            () -> world.getChunkSource().addTicketAndLoadWithRadius(ticket, position, 0),
                            () -> world.getChunkSource().getChunkNow(selected.chunkX(), selected.chunkZ()),
                            () -> world.getChunkSource().removeTicketWithRadius(ticket, position, 0));
                    slot.processed = false;
                    nextAdmissionSlot = (admissionStart + offset + 1) % requests.slots.size();
                } catch (RuntimeException failure) {
                    recordFailure(slot, failure);
                }
            }
        }

        private int requestLimit() { return adaptive.limit(); }

        private void setRequestLimit(int rate) {
            if (rate == 0) adaptive.useAutomatic();
            else adaptive.setFixed(rate);
        }

        private void updateRequestLimit() {
            if (!adaptive.automatic()) return;
            long now = System.nanoTime();
            long[] times = world.getServer().getTickTimesNanos();
            int tick = world.getServer().getTickCount();
            long sum = 0;
            int samples = 0;
            for (int i = 1; i <= Math.min(20, times.length); i++) {
                long value = times[Math.floorMod(tick - i, times.length)];
                if (value > 0) { sum += value; samples++; }
            }
            double meanMs = samples == 0 ? -1 : sum / (double)samples / 1e6;
            long age = now - owner.frameFeedbackNanos;
            boolean freshFrames = owner.hasFrameFeedback && age >= 0 && age <= 3_000_000_000L;
            int before = adaptive.limit();
            int after = adaptive.observe(now, meanMs, freshFrames ? owner.localFps : -1,
                    freshFrames ? owner.localFrameTarget : -1);
            if (after != before) RingWorldMod.LOGGER.info(
                    "RingWorld Atlas auto requests {} -> {} (mean tick {} ms, local FPS {})",
                    before, after, meanMs, freshFrames ? owner.localFps : "unavailable");
        }

        private void recordFailure(RingAtlasPregenerationBatch.Slot<LevelChunk> slot, RuntimeException exception) {
            lastError = Optional.ofNullable(exception.getMessage()).or(() -> Optional.of(exception.getClass().getSimpleName()));
            if (!slot.selection.failed(owner.ticks, MAX_RETRIES)) {
                fail(exception);
                return;
            }
            RingWorldMod.LOGGER.warn("Retrying RingWorld atlas chunk {} after failure {}/{}", slot.selection.selected(), slot.selection.retryAttempt(), MAX_RETRIES, exception);
            notifyProgress();
        }
        private void finish() {
            transition(AtlasPregenerationState.SAVING);
            finishCheckpoint();
        }
        private void finishCheckpoint() {
            if (state.isTerminal()) return;
            if (finalCheckpoint == null) {
                if (owner.checkpoints.busy()) return;
                commitPendingRevision(owner);
                finalCheckpoint = owner.checkpoints.request(owner.atlas, cancellationReason == null);
                if (finalCheckpoint == null) {
                    // Cancellation of a clean Atlas needs no additional write.
                    finishCancellation();
                    return;
                }
            }
            if (!finalCheckpoint.isDone()) return;
            try {
                RingAtlasCheckpointWriter.Result checkpoint = finalCheckpoint.join();
                if (cancellationReason != null) {
                    finishCancellation();
                    return;
                }
                transition(AtlasPregenerationState.COMPLETE);
                AtlasPregenerationResult result = new AtlasPregenerationResult(owner.atlas.worldHash(), completedChunks,
                        checkpoint.cells(), Duration.ofNanos(System.nanoTime() - startedNanos), owner.path);
                completion.complete(result);
                for (AtlasPregenerationListener listener : listeners) listener.onComplete(result);
            } catch (java.util.concurrent.CompletionException exception) {
                fail(exception.getCause());
            }
        }
        private void finishCancellation() {
            transition(AtlasPregenerationState.CANCELLED);
            completion.completeExceptionally(new IllegalStateException("atlas pregeneration " + cancellationReason));
            notifyProgress();
        }
        private void completeAlreadyVerified() {
            transition(AtlasPregenerationState.RUNNING);
            transition(AtlasPregenerationState.SAVING);
            transition(AtlasPregenerationState.COMPLETE);
            AtlasPregenerationResult result = new AtlasPregenerationResult(owner.atlas.worldHash(), 0,
                    owner.atlas.presentCount(), Duration.ZERO, owner.path);
            completion.complete(result);
            for (AtlasPregenerationListener listener : listeners) listener.onComplete(result);
        }
        private void cancelNow(String reason) {
            cancelNow(reason, 1);
        }
        private void cancelNow(String reason, int releaseAttempts) {
            cancelRequested = false;
            if (state.isTerminal()) {
                if (!releaseOutstandingRequest(true, releaseAttempts)
                        && releaseAttempts > 1) {
                    throw new IllegalStateException(
                            "could not release RingWorld atlas chunk ticket during " + reason);
                }
                return;
            }
            if (!releaseOutstandingRequest(true, releaseAttempts)) {
                if (releaseAttempts > 1) {
                    throw new IllegalStateException(
                            "could not release RingWorld atlas chunk ticket during " + reason);
                }
                return;
            }
            cancellationReason = reason;
            if (owner.stopping) {
                if (!flushCheckpoint(owner)) {
                    throw new IllegalStateException("could not checkpoint terrain atlas before " + reason);
                }
                finishCancellation();
            } else {
                // IDLE/PAUSED can remain in their state until cancellation is durable.
                if (state == AtlasPregenerationState.RUNNING) transition(AtlasPregenerationState.SAVING);
                // A pending completion save cannot acknowledge edits made before cancellation.
                finalCheckpoint = null;
                finishCheckpoint();
            }
        }
        private void cancelForUnload() {
            cancelNow("cancelled by world unload", TEARDOWN_RELEASE_ATTEMPTS);
        }
        private boolean releaseOutstandingRequest(boolean cancelLoad) {
            return releaseOutstandingRequest(cancelLoad, 1);
        }
        private boolean releaseOutstandingRequest(boolean cancelLoad, int releaseAttempts) {
            try {
                if (cancelLoad) requests.cancelAll(releaseAttempts);
                else for (var slot : requests.slots) requests.release(slot, false, releaseAttempts);
                return true;
            } catch (RuntimeException releaseFailure) {
                fail(new IllegalStateException("could not release RingWorld atlas chunk ticket", releaseFailure));
                return false;
            }
        }
        private void fail(Throwable error) {
            if (state.isTerminal()) return;
            if (!state.isTerminal()) transition(AtlasPregenerationState.FAILED);
            completion.completeExceptionally(error);
            for (AtlasPregenerationListener listener : listeners) listener.onFailure(error);
            notifyProgress();
        }
        private void transition(AtlasPregenerationState target) {
            if (state != target && !state.canTransitionTo(target)) throw new IllegalStateException("illegal atlas state transition " + state + " -> " + target);
            if (state == AtlasPregenerationState.RUNNING && target != AtlasPregenerationState.RUNNING) {
                rateElapsedNanos += Math.max(0L, System.nanoTime() - rateStartedNanos);
            }
            // The idle handle may predate a player loading thousands of cells.
            // Start the numerator and timer together, just as on resume.
            if (target == AtlasPregenerationState.RUNNING) {
                if (state == AtlasPregenerationState.IDLE || state == AtlasPregenerationState.PAUSED) {
                    startingPresentCells = owner.atlas.presentCount();
                    rateElapsedNanos = 0L;
                }
                rateStartedNanos = System.nanoTime();
            }
            state = target;
            notifyProgress();
        }
        private void notifyProgress() {
            published = snapshot();
            for (AtlasPregenerationListener listener : listeners) listener.onProgress(published);
        }
        private void refreshProgress() { published = snapshot(); }
    }
}
