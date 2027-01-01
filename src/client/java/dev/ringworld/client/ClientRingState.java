package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainAtlasRequestPayload;
import dev.ringworld.net.RingAtlasResumePayload;
import dev.ringworld.net.RingAtlasResumeResult;
import dev.ringworld.world.RingAtlasResume;
import dev.ringworld.world.RingAtlasCacheWriter;
import dev.ringworld.net.RingTerrainPreviewPayload;
import dev.ringworld.server.RingAtlasPregenerationService;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingPosition;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingTerrainPreviewStage;
import dev.ringworld.world.RingWallStyle;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingWorldSettings;
import dev.ringworld.world.RingWorldGenerationSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Client copy of the immutable settings received during login. */
public final class ClientRingState {
    private static volatile RingGeometry geometry;
    @Nullable private static volatile RingGeometry netherGeometry;
    private static volatile int wallHeightBlocks;
    private static volatile int surfaceReferenceY;
    private static volatile int terrainNoiseMapping;
    private static volatile int settingsFormatVersion;
    private static volatile RingWallStyle wallStyle = RingWallStyle.LEGACY;
    private static volatile boolean outsideBuilding = true;
    private static volatile boolean canControlBuilding;
    private static volatile RingSkyProfile skyProfile = RingSkyProfile.DEFAULT;
    private static volatile RingWorldGenerationSettings generationSettings =
            RingWorldGenerationSettings.DEFAULT;
    private static volatile long generatorSeed;
    private static volatile long layoutFingerprint;
    @Nullable private static volatile RingPosition cameraPosition;
    private static volatile long cameraSeamCrossings;
    private static volatile long seamCorrectionPackets;
    @Nullable private static volatile RingTerrainAtlas terrainAtlas;
    @Nullable private static volatile Object pendingAtlasInstall;
    @Nullable private static RingAtlasRepair pendingRepair;
    private static int batchStream, batchSequence;
    private record Partial(RingTerrainAtlas grid, byte[] offer) {}
    @Nullable private static Partial pendingResume;
    private static boolean resumeEnabled;
    private static long resumeRevision = -1L;
    @Nullable private static volatile RingTerrainPreview terrainPreview;
    private static volatile int terrainPreviewStage = -1;
    private static volatile long serverAtlasWorldHash;
    private static volatile boolean hasServerAtlasWorldHash;
    @Nullable private static Path terrainAtlasCachePath;
    private static int terrainAtlasRevision;
    private static final RingAtlasCachePolicy CACHE_POLICY = new RingAtlasCachePolicy();
    private static boolean terrainAtlasPendingRender;
    private static long lastTerrainAtlasPublishMillis;
    private static long terrainAtlasPendingSinceMillis;
    private static long lastTerrainAtlasChangeMillis;
    private static Path cacheDirectory = Path.of("ringworld-cache");
    private static final dev.ringworld.world.RingAtlasCacheWriter CACHE_WRITER =
            new dev.ringworld.world.RingAtlasCacheWriter();
    private static java.util.concurrent.CompletableFuture<Void> terrainAtlasSave;

    private ClientRingState() { }

    /** Platform bootstrap supplies its game-local cache directory before login. */
    public static synchronized void configureCacheDirectory(Path directory) {
        if (directory == null) throw new IllegalArgumentException("cache directory is required");
        cacheDirectory = directory.toAbsolutePath().normalize();
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, long newLayoutFingerprint) {
        set(newGeometry, newWallHeightBlocks, newSurfaceReferenceY,
                dev.ringworld.world.RingTerrainNoiseMapping.CURRENT,
                newLayoutFingerprint);
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, int newTerrainNoiseMapping,
                           long newLayoutFingerprint) {
        set(newGeometry, newWallHeightBlocks, newSurfaceReferenceY,
                newTerrainNoiseMapping, RingWallStyle.LEGACY, RingSkyProfile.DEFAULT,
                newLayoutFingerprint);
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, int newTerrainNoiseMapping,
                           RingWallStyle newWallStyle, long newLayoutFingerprint) {
        set(newGeometry, newWallHeightBlocks, newSurfaceReferenceY, newTerrainNoiseMapping,
                newWallStyle, RingSkyProfile.DEFAULT, newLayoutFingerprint);
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, int newTerrainNoiseMapping,
                           RingWallStyle newWallStyle, RingSkyProfile newSkyProfile,
                           long newLayoutFingerprint) {
        set(newGeometry, newWallHeightBlocks, newSurfaceReferenceY, newTerrainNoiseMapping,
                newWallStyle, newSkyProfile, 0L, newLayoutFingerprint);
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, int newTerrainNoiseMapping,
                           RingWallStyle newWallStyle, RingSkyProfile newSkyProfile,
                           long newGeneratorSeed, long newLayoutFingerprint) {
        set(newGeometry, newWallHeightBlocks, newSurfaceReferenceY, newTerrainNoiseMapping,
                newWallStyle, newSkyProfile, newGeneratorSeed,
                RingWorldSettings.FORMAT_VERSION, newLayoutFingerprint);
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, int newTerrainNoiseMapping,
                           RingWallStyle newWallStyle, RingSkyProfile newSkyProfile,
                           long newGeneratorSeed, int newSettingsFormatVersion,
                           long newLayoutFingerprint) {
        set(newGeometry, newWallHeightBlocks, newSurfaceReferenceY, newTerrainNoiseMapping,
                newWallStyle, newSkyProfile, RingWorldGenerationSettings.DEFAULT,
                newGeneratorSeed, newSettingsFormatVersion, newLayoutFingerprint);
    }

    public static void set(RingGeometry newGeometry, int newWallHeightBlocks,
                           int newSurfaceReferenceY, int newTerrainNoiseMapping,
                           RingWallStyle newWallStyle, RingSkyProfile newSkyProfile,
                           RingWorldGenerationSettings newGenerationSettings,
                           long newGeneratorSeed, int newSettingsFormatVersion,
                           long newLayoutFingerprint) {
        netherGeometry = null;
        axisFlightEnabled = false;
        geometry = newGeometry;
        dev.ringworld.world.RingTrackSpace.overworld(geometry);
        dev.ringworld.world.RingTrackSpace.nether(null);
        wallHeightBlocks = newWallHeightBlocks;
        surfaceReferenceY = newSurfaceReferenceY;
        terrainNoiseMapping = dev.ringworld.world.RingTerrainNoiseMapping.requireSupported(
                newTerrainNoiseMapping);
        if (newSettingsFormatVersion < 1
                || newSettingsFormatVersion > RingWorldSettings.FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported RingWorld settings format "
                    + newSettingsFormatVersion);
        }
        settingsFormatVersion = newSettingsFormatVersion;
        wallStyle = java.util.Objects.requireNonNull(newWallStyle, "wallStyle");
        skyProfile = java.util.Objects.requireNonNull(newSkyProfile, "skyProfile");
        generationSettings = java.util.Objects.requireNonNull(
                newGenerationSettings, "generationSettings");
        generatorSeed = newGeneratorSeed;
        layoutFingerprint = newLayoutFingerprint;
        cameraPosition = null;
        cameraSeamCrossings = 0;
        seamCorrectionPackets = 0;
        terrainAtlas = null;
        pendingRepair = null;
        batchStream = batchSequence = 0;
        pendingResume = null;
        resumeEnabled = false;
        resumeRevision = -1L;
        pendingAtlasInstall = null;
        terrainPreview = null;
        terrainPreviewStage = -1;
        serverAtlasWorldHash = 0L;
        hasServerAtlasWorldHash = false;
        terrainAtlasCachePath = null;
        terrainAtlasSave = null;
        terrainAtlasRevision++;
        CACHE_POLICY.reset(false);
        terrainAtlasPendingRender = false;
        terrainAtlasPendingSinceMillis = 0L;
        lastTerrainAtlasChangeMillis = 0L;
        lastTerrainAtlasPublishMillis = 0L;
    }

    /** The same offset seed places a dripstone model and its hitbox on every periodic image. */
    public static BlockPos dripstoneOffsetPosition(BlockState state, BlockPos position) {
        if (!state.is(Blocks.POINTED_DRIPSTONE)) return position;
        RingGeometry ring = terrainGeometry();
        if (ring == null) return position;
        int x = ring.wrapBlockX(position.getX());
        int z = ring.wrapBlockZ(position.getZ());
        return x == position.getX() && z == position.getZ() ? position : new BlockPos(x, position.getY(), z);
    }

    private static volatile boolean axisFlightEnabled;

    public static boolean axisFlightEnabled() {
        return axisFlightEnabled;
    }

    public static void enableAxisFlight(dev.ringworld.net.RingAxisFlightPayload payload) {
        if (geometry != null && layoutFingerprint == payload.fingerprint()) axisFlightEnabled = true;
    }

    public static void setNetherTopology(dev.ringworld.net.RingNetherTopologyPayload payload) {
        RingGeometry source = geometry;
        if (source == null || payload.fingerprint() != layoutFingerprint) return;
        netherGeometry = payload.enabled() ? source.netherTorus() : null;
        dev.ringworld.world.RingTrackSpace.nether(netherGeometry);
    }

    @Nullable
    public static RingGeometry terrainGeometry() {
        var client = Minecraft.getInstance();
        if (client.level != null && client.level.dimension() == Level.NETHER)
            return netherGeometry;
        return geometry();
    }

    @Nullable
    public static RingGeometry geometry() {
        return geometry(Minecraft.getInstance().level);
    }

    @Nullable
    public static RingGeometry geometry(@Nullable ClientLevel world) {
        return geometry != null && world != null && world.dimension() == Level.OVERWORLD
                ? geometry : null;
    }

    public static int wallHeightBlocks() { return wallHeightBlocks; }
    public static int surfaceReferenceY() { return surfaceReferenceY; }
    public static int terrainNoiseMapping() { return terrainNoiseMapping; }
    public static int settingsFormatVersion() { return settingsFormatVersion; }
    public static RingWallStyle wallStyle() { return wallStyle; }
    public static boolean outsideBuilding() { return outsideBuilding; }
    public static boolean canControlBuilding() { return canControlBuilding; }
    public static void setBuildingSettings(dev.ringworld.net.RingBuildingSettingsPayload payload) {
        if (payload.fingerprint() != layoutFingerprint) return;
        outsideBuilding = payload.enabled();
        canControlBuilding = payload.canControl();
    }
    public static RingSkyProfile skyProfile() { return skyProfile; }
    public static RingWorldGenerationSettings generationSettings() { return generationSettings; }
    public static long generatorSeed() { return generatorSeed; }
    public static void setSkyProfile(RingSkyProfile profile) {
        skyProfile = java.util.Objects.requireNonNull(profile, "profile");
    }
    public static long layoutFingerprint() { return layoutFingerprint; }

    /**
     * Tracks the continuous client presentation chart. It also protects against a canonical
     * correction from an older server without interpolating across the full
     * circumference.
     */
    public static void updateCameraPosition(double canonicalX) {
        RingGeometry currentGeometry = geometry();
        if (currentGeometry == null) return;
        RingPosition previous = cameraPosition;
        if (previous == null) {
            cameraPosition = RingPosition.fromPresentationX(canonicalX, currentGeometry);
            return;
        }
        double nearest = currentGeometry.nearestImageX(canonicalX, previous.presentationX(currentGeometry));
        RingPosition next = RingPosition.fromPresentationX(nearest, currentGeometry);
        if (next.chartIndex() != previous.chartIndex()) cameraSeamCrossings++;
        cameraPosition = next;
    }

    @Nullable
    public static RingPosition cameraPosition() { return cameraPosition; }

    /** Account for a change of origin without inventing a seam crossing. */
    public static void shiftPresentationOrigin(int dx) {
        RingPosition previous = cameraPosition;
        RingGeometry ring = geometry();
        if (previous != null && ring != null && dx != 0) {
            cameraPosition = RingPosition.fromPresentationX(previous.presentationX(ring) + dx, ring);
        }
    }

    public static long cameraSeamCrossings() { return cameraSeamCrossings; }

    public static void recordSeamCorrectionPacket() { seamCorrectionPackets++; }

    public static long seamCorrectionPackets() { return seamCorrectionPackets; }

    private static final java.util.concurrent.ExecutorService CACHE_READER =
            java.util.concurrent.Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().daemon().name("RingWorld Atlas cache reader").factory());

    /** Accept previews immediately. Request tiles once this session's cache check finishes. */
    public static void installTerrainAtlas(RingTerrainAtlasMetadataPayload metadata,
                                           java.util.function.Consumer<RingTerrainAtlasRequestPayload> requestTiles) {
        RingGeometry current = geometry;
        if (current == null) return;
        if (!metadata.matches(current)) {
            RingWorldMod.LOGGER.warn("Ignoring inconsistent RingWorld terrain atlas metadata");
            return;
        }
        // Even identical metadata can belong to a newer connection. Keep a
        // unique request identity without constructing a throwaway grid.
        Object request = new Object();
        Path cache = cacheDirectory.resolve(
                "terrain-" + Long.toUnsignedString(metadata.worldHash(), 16) + ".rwat.gz");
        terrainAtlas = null;
        pendingRepair = null;
        batchStream = batchSequence = 0;
        pendingResume = null;
        resumeEnabled = false;
        resumeRevision = -1L;
        pendingAtlasInstall = request;
        serverAtlasWorldHash = metadata.worldHash();
        hasServerAtlasWorldHash = true;
        terrainAtlasCachePath = cache;
        terrainAtlasSave = null;
        terrainAtlasRevision++;
        CACHE_POLICY.reset(false);
        terrainAtlasPendingRender = false;
        lastTerrainAtlasChangeMillis = 0L;
        lastTerrainAtlasPublishMillis = 0L;
        var client = Minecraft.getInstance();
        var connection = client.getConnection();
        var server = client.getSingleplayerServer();
        boolean remoteResume = metadata.complete() && connection != null
                && !connection.getConnection().isMemoryConnection()
                && !Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)
                && RingClientPayloadTransport.canSend(RingAtlasResumePayload.ID)
                && RingClientPayloadTransport.canSend(dev.ringworld.net.RingAtlasBatchReceipt.ID);
        var local = java.util.concurrent.CompletableFuture.<AtlasInstall>completedFuture(null);
        if (server != null && connection != null && connection.getConnection().isMemoryConnection()
                && metadata.complete()
                && !Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)
                && !Boolean.getBoolean("ringworld.disableLocalAtlasSnapshot")) {
            // The server thread owns the live Atlas. Do not wait on it from the
            // render thread, or hold up a normal join if it is paused or closing.
            try {
                local = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    if (pendingAtlasInstall != request) return null;
                    var overworld = server.getLevel(Level.OVERWORLD);
                    if (overworld == null) return null;
                    var atlas = RingAtlasPregenerationService.atlas(overworld);
                    var snapshot = integratedAtlasInstall(current, metadata, atlas);
                    if (snapshot != null && pendingAtlasInstall == request) {
                        dev.ringworld.server.RingTerrainAtlasServer.holdLocalChanges(overworld, atlas);
                    }
                    return snapshot;
                }, server).completeOnTimeout(null, 1, java.util.concurrent.TimeUnit.SECONDS)
                        .exceptionally(error -> {
                            RingWorldMod.LOGGER.debug("Local Atlas unavailable, checking client cache", error);
                            return null;
                        });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                // A server shutting down may no longer be accepting work.
            }
        }
        local.thenAcceptAsync(snapshot -> {
            if (pendingAtlasInstall != request) return;
            // The last committed cache may have been too old for the server to repair.
            // A partial sibling is evidence of a subsequent cold download. Prefer an
            // exact hit, then reuse that progress instead of retrying an old revision.
            boolean interrupted = remoteResume && snapshot == null && hasPartial(cache);
            RingTerrainAtlas cached = snapshot == null
                    ? readAtlasCache(cache, current, metadata, !interrupted, remoteResume) : null;
            if (pendingAtlasInstall != request) return;
            Partial partial;
            if (remoteResume && cached != null && !cached.isComplete()) {
                // A stale complete file has been demoted to an unverified offer.
                // Even a rejected offer must leave an empty visible grid.
                partial = preparePartial(cached);
                cached = null;
            } else {
                partial = interrupted && cached == null ? readPartial(cache, current, metadata) : null;
            }
            boolean diskHit = cached != null;
            var prepared = snapshot != null ? snapshot : prepareAtlasInstall(current, metadata, cached);
            var result = prepared.subscription();
            client.execute(() -> {
                if (pendingAtlasInstall != request || client.getConnection() != connection
                        || client.getSingleplayerServer() != server) return;
                pendingAtlasInstall = null;
                resumeEnabled = remoteResume;
                boolean repair = prepared.repair();
                terrainAtlas = prepared.visible();
                pendingRepair = repair ? new RingAtlasRepair(metadata, result, requestTiles) : null;
                CACHE_POLICY.reset(metadata.complete() && !terrainAtlas.isComplete());
                terrainAtlasRevision++;
                RingWorldMod.LOGGER.info("RingWorld terrain atlas ready: {}/{} cached cells ({}%, {})",
                        terrainAtlas.presentCount(), terrainAtlas.cellCount(), Math.round(terrainAtlas.completion() * 1000.0) / 10.0,
                        snapshot != null ? "integrated snapshot" : repair ? "checking prior cache"
                                : diskHit ? "disk" : "tile stream");
                if (partial != null) {
                    pendingResume = partial;
                    RingClientPayloadTransport.send(new RingAtlasResumePayload(metadata.worldHash(),
                            metadata.sampleStep(), metadata.columns(), metadata.rows(), partial.offer()));
                    return;
                }
                // Even a local hit must subscribe. The server verifies the
                // revision and fingerprint again and streams any intervening edits.
                requestTiles.accept(new RingTerrainAtlasRequestPayload(metadata.worldHash(), result.revision(),
                        result.isComplete(), result.isComplete() ? result.contentFingerprint() : metadata.contentFingerprint()));
            });
        }, CACHE_READER);
    }

    record AtlasInstall(RingTerrainAtlas visible, RingTerrainAtlas subscription) {
        boolean repair() { return visible != subscription; }
    }

    // Integrated server thread only. Spawn updates can advance the Atlas between
    // sending metadata and servicing this callback. Take the newer revision and
    // its fingerprint together from the owner. Never upgrade a disk candidate.
    @Nullable
    static AtlasInstall integratedAtlasInstall(RingGeometry geometry,
            RingTerrainAtlasMetadataPayload metadata, RingTerrainAtlas live) {
        if (!metadata.complete() || !metadata.matches(geometry) || live.revision() < metadata.revision()) return null;
        long fingerprint = live.revision() == metadata.revision()
                ? metadata.contentFingerprint() : live.contentFingerprint();
        return live.snapshotIfMatching(geometry, metadata.worldHash(), live.revision(),
                        metadata.sampleStep(), fingerprint)
                .map(copy -> new AtlasInstall(copy, copy)).orElse(null);
    }

    // Runs on CACHE_READER after grid validation. A repair candidate must stay
    // private until the ordered commit verifies it. A hit needs no second grid.
    static AtlasInstall prepareAtlasInstall(RingGeometry geometry,
            RingTerrainAtlasMetadataPayload metadata, @Nullable RingTerrainAtlas cached) {
        if (cached != null && (!cached.isComplete() || cached.revision() == metadata.revision())) {
            return new AtlasInstall(cached, cached);
        }
        var fresh = new RingTerrainAtlas(geometry, metadata.worldHash(), metadata.sampleStep());
        return new AtlasInstall(fresh, cached == null ? fresh : cached);
    }

    private static boolean hasPartial(Path cache) {
        CACHE_WRITER.awaitPartial(cache);
        return Files.isRegularFile(RingAtlasCacheWriter.partialPath(cache));
    }

    @Nullable
    private static RingTerrainAtlas readAtlasCache(Path cache, RingGeometry geometry,
                                                    RingTerrainAtlasMetadataPayload metadata, boolean allowRepair,
                                                    boolean remoteResume) {
        try {
            if (Files.exists(cache)) {
                long bytes = (long)metadata.columns() * metadata.rows() * RingTerrainAtlas.ESTIMATED_BYTES_PER_CELL;
                if (allowRepair && metadata.complete() && bytes <= Runtime.getRuntime().maxMemory() / 8) {
                    if (remoteResume) {
                        return RingTerrainAtlas.loadDownloadCandidate(cache, geometry, metadata.worldHash(),
                                metadata.revision(), metadata.sampleStep(), metadata.contentFingerprint()).orElse(null);
                    }
                    return RingTerrainAtlas.loadJoinCandidate(cache, geometry, metadata.worldHash(),
                            metadata.revision(), metadata.sampleStep(), metadata.contentFingerprint()).orElse(null);
                }
                return RingTerrainAtlas.loadMatchingCache(cache, geometry, metadata.worldHash(),
                        metadata.revision(), metadata.sampleStep(), metadata.contentFingerprint()).orElse(null);
            }
        } catch (IOException exception) {
            RingWorldMod.LOGGER.warn("Ignoring invalid client RingWorld terrain cache {}", cache, exception);
        }
        return null;
    }

    @Nullable
    private static Partial readPartial(Path cache, RingGeometry geometry, RingTerrainAtlasMetadataPayload metadata) {
        Path path = RingAtlasCacheWriter.partialPath(cache);
        try {
            RingTerrainAtlas grid = RingTerrainAtlas.loadPartial(path, geometry, metadata.worldHash(),
                    metadata.sampleStep()).orElse(null);
            if (grid != null) return preparePartial(grid);
        } catch (IOException invalid) {
            RingWorldMod.LOGGER.warn("Ignoring unreadable partial Atlas {}", path, invalid);
        }
        return null;
    }

    @Nullable
    private static Partial preparePartial(RingTerrainAtlas grid) {
        byte[] offer = RingAtlasResume.prepare(grid);
        return offer.length == 0 ? null : new Partial(grid, offer);
    }

    /** A selection always precedes new batches. An ordered final proof replaces
     * only the first revision marker after a successful selection. */
    public static void applyAtlasResume(RingAtlasResumeResult result) {
        RingTerrainAtlas atlas = terrainAtlas;
        if (atlas == null || atlas.worldHash() != result.worldHash()) return;
        if (result.groups().length != 0) {
            Partial partial = pendingResume;
            if (partial == null) return;
            pendingResume = null;
            if (result.revision() < 0 || !RingAtlasResume.retain(partial.grid(), partial.offer(), result.groups())) {
                retryCold(atlas);
                return;
            }
            terrainAtlas = partial.grid();
            resumeRevision = result.revision();
            terrainAtlasRevision++;
            RingWorldMod.LOGGER.info("Resumed RingWorld terrain atlas with {} verified cells",
                    partial.grid().presentCount());
        } else if (resumeRevision >= 0L) {
            if (!RingAtlasResume.verified(atlas, resumeRevision, result.revision(), result.contentFingerprint())) {
                retryCold(atlas);
                return;
            }
            resumeRevision = -1L;
            commitTerrainAtlasRevision(atlas.worldHash(), result.revision());
        }
    }

    private static void retryCold(RingTerrainAtlas atlas) {
        RingWorldMod.LOGGER.warn("Atlas resume verification failed, requesting full replay");
        pendingResume = null;
        resumeRevision = -1L;
        batchStream = batchSequence = 0;
        terrainAtlas = new RingTerrainAtlas(atlas.geometry(), atlas.worldHash(), atlas.sampleStep());
        CACHE_POLICY.reset(true);
        terrainAtlasRevision++;
        RingClientPayloadTransport.send(new RingTerrainAtlasRequestPayload(atlas.worldHash(), 0L, false, 0L));
    }

    public static void applyTerrainAtlasTile(long worldHash, int tileX, int tileZ, byte[] data) {
        RingTerrainAtlas atlas = terrainAtlas;
        if (atlas == null || atlas.worldHash() != worldHash) return;
        pendingResume = null;
        try {
            boolean wasComplete = atlas.isComplete();
            boolean changed = atlas.applyTile(tileX, tileZ, data);
            if (pendingRepair != null) {
                if (atlas.isComplete()) pendingRepair = null;
                else pendingRepair.received(tileX, tileZ, data);
            }
            if (changed) atlasChanged(atlas, wasComplete);
        } catch (IOException | IndexOutOfBoundsException exception) {
            RingWorldMod.LOGGER.warn("Rejected invalid RingWorld terrain atlas tile {},{}", tileX, tileZ, exception);
        }
    }

    /** Client owner only. Acknowledge after application, never merely on socket receipt. */
    public static void applyAtlasBatch(dev.ringworld.net.RingAtlasBatchPayload payload) {
        RingTerrainAtlas atlas = terrainAtlas;
        if (atlas == null || atlas.worldHash() != payload.worldHash()
                || !RingClientPayloadTransport.canSend(dev.ringworld.net.RingAtlasBatchReceipt.ID)) return;
        pendingResume = null;
        boolean accepted = false;
        if (payload.sequence() == 0 && (batchSequence == 0 || batchStream != payload.stream())) {
            batchStream = payload.stream();
            batchSequence = 0;
        }
        try {
            if (payload.stream() != batchStream || batchSequence < 0 || payload.sequence() != batchSequence) {
                throw new IOException("Unexpected Atlas batch sequence");
            }
            boolean wasComplete = atlas.isComplete();
            boolean changed = dev.ringworld.world.RingAtlasBatch.apply(atlas, payload.data());
            // Only a cold stream uses this channel. Its complete replay supersedes
            // any speculative repair candidate retained for an older disk cache.
            pendingRepair = null;
            if (changed) atlasChanged(atlas, wasComplete);
            batchSequence++;
            accepted = true;
        } catch (IOException | IndexOutOfBoundsException invalid) {
            batchSequence = -1;
            RingWorldMod.LOGGER.warn("Rejected invalid RingWorld Atlas batch", invalid);
        }
        RingClientPayloadTransport.send(new dev.ringworld.net.RingAtlasBatchReceipt(
                payload.worldHash(), payload.stream(), payload.sequence(), accepted));
    }

    private static void atlasChanged(RingTerrainAtlas atlas, boolean wasComplete) {
        boolean becameComplete = !wasComplete && atlas.isComplete();
        CACHE_POLICY.markDirty();
        long now = System.currentTimeMillis();
        if (!terrainAtlasPendingRender) terrainAtlasPendingSinceMillis = now;
        terrainAtlasPendingRender = true;
        lastTerrainAtlasChangeMillis = now;
        // Force the first complete surface immediately. Later updates to
        // an already-complete atlas use the normal coalescing windows so
        // a dirty-tile burst cannot rebuild the full texture and mesh for
        // every packet.
        saveTerrainAtlasIfDue(becameComplete);
        if (becameComplete) {
            RingWorldMod.LOGGER.info("RingWorld terrain atlas download complete: {} cells",
                    atlas.presentCount());
        }
    }

    /** Accepts an ordered server tile batch and schedules its cache checkpoint. */
    public static void commitTerrainAtlasRevision(long worldHash, long revision) {
        RingTerrainAtlas atlas = terrainAtlas;
        if (atlas == null || atlas.worldHash() != worldHash) return;
        if (resumeRevision >= 0L) {
            retryCold(atlas);
            return;
        }
        try {
            if (!atlas.isComplete() && pendingRepair != null && revision >= 0L) {
                RingAtlasRepair repair = pendingRepair;
                pendingRepair = null;
                atlas = repair.finish(revision);
                if (atlas == null) {
                    RingWorldMod.LOGGER.info("Atlas changed during cache repair, requesting the complete stream");
                    return;
                }
                terrainAtlas = atlas;
                terrainAtlasPendingRender = true;
                publishTerrainAtlasIfDue(true);
                RingWorldMod.LOGGER.info("Verified repaired RingWorld terrain atlas at revision {}", revision);
            }
            if (!atlas.isComplete() || (revision >= 0L && revision < atlas.revision())) return;
            boolean firstCommit = CACHE_POLICY.waitingForCommit();
            if (!atlas.commitRevision(revision) && !firstCommit) return;
            CACHE_POLICY.committed();
            // Changed tiles already request a visual publication. A revision
            // commit is a durable transaction marker, not a texture change;
            // forcing another render generation here rebuilt an identical
            // complete-ring texture after every tile batch.
            saveTerrainAtlasCacheIfDue(firstCommit);
            RingWorldMod.LOGGER.info("RingWorld terrain atlas revision {} committed", revision);
        } catch (IOException exception) {
            RingWorldMod.LOGGER.warn("Rejected invalid RingWorld terrain atlas revision {}", revision, exception);
        }
    }

    @Nullable
    public static RingTerrainAtlas terrainAtlas() { return terrainAtlas; }
    @Nullable
    public static RingTerrainPreview terrainPreview() { return terrainPreview; }
    public static int terrainPreviewStage() { return terrainPreviewStage; }

    public static void installTerrainPreview(RingTerrainPreviewPayload payload) {
        if (!hasServerAtlasWorldHash || serverAtlasWorldHash != payload.worldHash()) return;
        try {
            RingTerrainPreviewStage stage = RingTerrainPreviewStage.fromWireValue(payload.stage());
            RingTerrainPreview decoded = RingTerrainPreview.decode(payload.data());
            if (decoded.worldHash() != payload.worldHash()) {
                RingWorldMod.LOGGER.warn("Rejected RingWorld terrain preview with mismatched world identity");
                return;
            }
            terrainPreview = decoded;
            terrainPreviewStage = stage.wireValue();
            terrainAtlasRevision++;
            RingWorldMod.LOGGER.info("RingWorld {} terrain preview ready: {}x{} ({} compressed bytes)",
                    stage.logLabel(), decoded.columns(), decoded.rows(), payload.data().length);
        } catch (IOException | RuntimeException exception) {
            RingWorldMod.LOGGER.warn("Rejected invalid RingWorld terrain preview", exception);
        }
    }
    static boolean downloadingAtlas() { return CACHE_POLICY.waitingForCommit(); }
    public static int terrainAtlasRevision() { return terrainAtlasRevision; }
    public static long terrainAtlasDurableRevision() {
        RingTerrainAtlas atlas = terrainAtlas;
        return atlas == null ? 0L : atlas.revision();
    }
    public static long serverAtlasWorldHash() { return serverAtlasWorldHash; }
    public static boolean hasServerAtlasWorldHash() { return hasServerAtlasWorldHash; }

    /** Raw teardown assertion; unlike {@link #geometry()}, this does not depend on the active level. */
    public static boolean sessionCleared() {
        return !axisFlightEnabled && geometry == null && netherGeometry == null
                && wallHeightBlocks == 0
                && surfaceReferenceY == 0
                && terrainNoiseMapping == 0
                && settingsFormatVersion == 0
                && wallStyle.equals(RingWallStyle.LEGACY)
                && skyProfile.equals(RingSkyProfile.DEFAULT)
                && outsideBuilding
                && !canControlBuilding
                && generationSettings.equals(RingWorldGenerationSettings.DEFAULT)
                && generatorSeed == 0L
                && layoutFingerprint == 0L
                && cameraPosition == null
                && cameraSeamCrossings == 0L
                && seamCorrectionPackets == 0L
                && terrainAtlas == null
                && pendingAtlasInstall == null
                && pendingRepair == null
                && pendingResume == null && resumeRevision < 0L && !resumeEnabled
                && terrainPreview == null
                && terrainPreviewStage == -1
                && serverAtlasWorldHash == 0L
                && !hasServerAtlasWorldHash
                && terrainAtlasCachePath == null
                && CACHE_POLICY.idle()
                && !terrainAtlasPendingRender;
    }

    /** Publish the completed image immediately. Cache the ordered revision separately. */
    public static void saveTerrainAtlasIfDue(boolean force) {
        publishTerrainAtlasIfDue(force);
        saveTerrainAtlasCacheIfDue(force);
    }

    private static void saveTerrainAtlasCacheIfDue(boolean force) {
        if (terrainAtlasSave != null && terrainAtlasSave.isCompletedExceptionally()) {
            CACHE_POLICY.markDirty();
            terrainAtlasSave = null;
        }
        RingTerrainAtlas atlas = terrainAtlas;
        Path cache = terrainAtlasCachePath;
        if (atlas == null || cache == null) return;
        long now = System.currentTimeMillis();
        if (!CACHE_POLICY.due(force, atlas.isComplete(), now, lastTerrainAtlasChangeMillis)) return;
        long snapshotStarted = System.nanoTime();
        terrainAtlasSave = CACHE_WRITER.submit(cache, atlas);
        long snapshotNanos = System.nanoTime() - snapshotStarted;
        if (snapshotNanos >= 16_000_000L) RingWorldMod.LOGGER.warn(
                "RingWorld render stall candidate: cache snapshot/submission took {} ms",
                snapshotNanos / 1_000_000.0);
        terrainAtlasSave.whenComplete((ignored, exception) -> {
            if (exception != null) RingWorldMod.LOGGER.error(
                    "Could not save client RingWorld terrain atlas " + cache, exception);
        });
        CACHE_POLICY.submitted(now);
    }

    /** Avoids rebuilding the complete-ring texture once per incoming network tile. */
    private static void publishTerrainAtlasIfDue(boolean force) {
        if (!terrainAtlasPendingRender) return;
        long now = System.currentTimeMillis();
        if (!force) {
            RingTerrainAtlas atlas = terrainAtlas;
            if (atlas != null && atlas.isComplete()) {
                // Distant LOD may trail authoritative block state briefly.
                // Batch natural leaf/fluid/terrain settling into one upload
                // after three quiet seconds, while bounding continuous churn
                // to a ten-second maximum delay.
                boolean quiet = now - lastTerrainAtlasChangeMillis >= 3_000L;
                boolean maximumDelayReached = now - terrainAtlasPendingSinceMillis >= 10_000L;
                if (!quiet && !maximumDelayReached) return;
            } else if (now - lastTerrainAtlasPublishMillis < 1_000L) {
                return;
            }
        }
        terrainAtlasRevision++;
        terrainAtlasPendingRender = false;
        lastTerrainAtlasPublishMillis = now;
        terrainAtlasPendingSinceMillis = 0L;
    }

    /** Starts a fresh track after an intentional test-only long teleport. */
    public static void resetCameraContinuity(double logicalX) {
        RingGeometry currentGeometry = geometry();
        if (currentGeometry == null) return;
        cameraPosition = RingPosition.fromPresentationX(logicalX, currentGeometry);
        cameraSeamCrossings = 0;
        seamCorrectionPackets = 0;
    }

    public static void clear() {
        if (resumeEnabled && batchSequence > 0 && CACHE_POLICY.waitingForCommit()
                && terrainAtlas != null && terrainAtlasCachePath != null && RingAtlasResume.canSave(terrainAtlas)) {
            int cells = terrainAtlas.presentCount();
            CACHE_WRITER.interrupted(terrainAtlasCachePath, terrainAtlas).whenComplete((ignored, error) -> {
                if (error == null) RingWorldMod.LOGGER.info("Saved interrupted Atlas with {} cells", cells);
                else RingWorldMod.LOGGER.warn("Could not save interrupted Atlas", error);
            });
        }
        saveTerrainAtlasIfDue(true);
        netherGeometry = null;
        axisFlightEnabled = false;
        geometry = null;
        dev.ringworld.world.RingTrackSpace.overworld(null);
        dev.ringworld.world.RingTrackSpace.nether(null);
        wallHeightBlocks = 0;
        surfaceReferenceY = 0;
        terrainNoiseMapping = 0;
        settingsFormatVersion = 0;
        wallStyle = RingWallStyle.LEGACY;
        skyProfile = RingSkyProfile.DEFAULT;
        outsideBuilding = true;
        canControlBuilding = false;
        generationSettings = RingWorldGenerationSettings.DEFAULT;
        layoutFingerprint = 0L;
        generatorSeed = 0L;
        cameraPosition = null;
        cameraSeamCrossings = 0;
        seamCorrectionPackets = 0;
        terrainAtlas = null;
        pendingRepair = null;
        batchStream = batchSequence = 0;
        pendingResume = null;
        resumeEnabled = false;
        resumeRevision = -1L;
        pendingAtlasInstall = null;
        terrainPreview = null;
        terrainPreviewStage = -1;
        serverAtlasWorldHash = 0L;
        hasServerAtlasWorldHash = false;
        terrainAtlasCachePath = null;
        // Queued immutable snapshots retain their own paths and finish in order.
        // Their completions must never mark a later session dirty.
        terrainAtlasSave = null;
        CACHE_POLICY.reset(false);
        terrainAtlasPendingRender = false;
        lastTerrainAtlasPublishMillis = 0L;
        terrainAtlasPendingSinceMillis = 0L;
        lastTerrainAtlasChangeMillis = 0L;
        terrainAtlasRevision++;
    }
}
