package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.net.RingTerrainAtlasRequestPayload;
import dev.ringworld.net.RingAtlasResumePayload;
import dev.ringworld.net.RingAtlasResumeResult;
import dev.ringworld.world.RingAtlasResume;
import dev.ringworld.world.RingAtlasCacheWriter;
import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainPreviewPayload;
import dev.ringworld.world.RingBlockCoordinates;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingPosition;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingTerrainPreviewStage;
import dev.ringworld.world.RingWallStyle;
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
    private static volatile RingGeometry nether;

    public static void configureNether(boolean enabled) {
        nether = enabled && geometry != null ? geometry.netherTorus() : null;
        dev.ringworld.server.RingNether.setClientGeometry(nether);
    }

    @Nullable public static RingGeometry netherGeometry() { return nether; }

    /** Terrain and packet mapping only. The Atlas and sky always use geometry(). */
    @Nullable public static RingGeometry terrainGeometry() {
        ClientLevel world = Minecraft.getInstance().level;
        return world != null && world.dimension() == Level.NETHER ? nether : geometry(world);
    }
    private static volatile int wallHeightBlocks;
    private static volatile int surfaceReferenceY;
    private static volatile int terrainNoiseMapping;
    private static volatile int settingsFormatVersion;
    private static volatile RingWallStyle wallStyle = RingWallStyle.LEGACY;
    private static volatile boolean outsideBuilding = true;
    private static volatile boolean canControlBuilding;
    private static volatile long buildingSettingsUpdates;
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
    private static int batchStream, batchSequence;
    private record Partial(RingTerrainAtlas grid, byte[] offer) {}
    @Nullable private static Partial pendingResume;
    private static long resumeRevision = -1L;
    private static boolean waitingForResumeCommit;
    @Nullable private static volatile RingTerrainPreview terrainPreview;
    private static volatile int terrainPreviewStage = -1;
    private static volatile long serverAtlasWorldHash;
    private static volatile boolean hasServerAtlasWorldHash;
    @Nullable private static Path terrainAtlasCachePath;
    private static int terrainAtlasRevision;
    private static boolean terrainAtlasDirty;
    private static boolean terrainAtlasPendingRender;
    private static long lastTerrainAtlasSaveMillis;
    private static long lastTerrainAtlasPublishMillis;
    private static long terrainAtlasPendingSinceMillis;
    private static long lastTerrainAtlasChangeMillis;
    private static Path cacheDirectory = Path.of("ringworld-cache");
    private static final dev.ringworld.world.RingAtlasCacheWriter CACHE_WRITER =
            new dev.ringworld.world.RingAtlasCacheWriter(RingAtlasNativeCacheMemory::allocate);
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
        CACHE_WRITER.discardReusableSnapshots();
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
        geometry = newGeometry;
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
        batchStream = batchSequence = 0;
        pendingResume = null;
        resumeRevision = -1L;
        waitingForResumeCommit = false;
        pendingAtlasInstall = null;
        terrainPreview = null;
        terrainPreviewStage = -1;
        serverAtlasWorldHash = 0L;
        hasServerAtlasWorldHash = false;
        terrainAtlasCachePath = null;
        terrainAtlasRevision++;
        terrainAtlasDirty = false;
        terrainAtlasPendingRender = false;
        terrainAtlasPendingSinceMillis = 0L;
        lastTerrainAtlasChangeMillis = 0L;
        lastTerrainAtlasSaveMillis = 0L;
        lastTerrainAtlasPublishMillis = 0L;
    }

    /** The model and hitbox share the server seed on every periodic image. */
    public static BlockPos dripstoneOffsetPosition(BlockState state, BlockPos position) {
        if (!state.is(Blocks.POINTED_DRIPSTONE)) return position;
        RingGeometry ring = terrainGeometry();
        return ring == null ? position : RingBlockCoordinates.canonicalBlockPos(position, ring);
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
    static long buildingSettingsUpdates() { return buildingSettingsUpdates; }
    public static void setBuildingSettings(dev.ringworld.net.RingBuildingSettingsPayload payload) {
        if (geometry == null || payload.fingerprint() != layoutFingerprint) return;
        outsideBuilding = payload.enabled();
        canControlBuilding = payload.canControl();
        buildingSettingsUpdates = Math.incrementExact(buildingSettingsUpdates);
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
                    task -> {
                        Thread reader = new Thread(task, "RingWorld Atlas cache reader");
                        reader.setDaemon(true);
                        return reader;
                    });

    /** Accept previews immediately. Request tiles once this session's cache check finishes. */
    public static void installTerrainAtlas(RingTerrainAtlasMetadataPayload metadata,
                                           java.util.function.Consumer<Boolean> requestTiles) {
        installTerrainAtlas(metadata, requestTiles, CACHE_READER, Minecraft.getInstance());
    }

    static void installTerrainAtlas(RingTerrainAtlasMetadataPayload metadata,
            java.util.function.Consumer<Boolean> requestTiles, java.util.concurrent.Executor reader,
            java.util.concurrent.Executor client) {
        RingGeometry current = geometry;
        if (current == null || metadata.tileSize() != RingTerrainAtlas.TILE_SIZE
                || metadata.sampleStep() != RingTerrainAtlas.SAMPLE_STEP_BLOCKS || metadata.revision() < 0L) return;
        if (!RingTerrainAtlas.matchesGrid(current, metadata.sampleStep(), metadata.columns(), metadata.rows())) {
            RingWorldMod.LOGGER.warn("Server RingWorld terrain atlas dimensions do not match ring geometry");
            return;
        }
        Path cache = cacheDirectory.resolve(
                "terrain-" + Long.toUnsignedString(metadata.worldHash(), 16) + ".rwat.gz");
        terrainAtlas = null;
        // A repeated metadata packet is a new installation, even for an identical world.
        Object install = new Object();
        pendingAtlasInstall = install;
        batchStream = batchSequence = 0;
        pendingResume = null;
        resumeRevision = -1L;
        waitingForResumeCommit = false;
        serverAtlasWorldHash = metadata.worldHash();
        hasServerAtlasWorldHash = true;
        terrainAtlasCachePath = cache;
        terrainAtlasSave = null;
        terrainAtlasRevision++;
        terrainAtlasDirty = false;
        terrainAtlasPendingRender = false;
        var connection = client instanceof Minecraft game ? game.getConnection() : null;
        var server = client instanceof Minecraft game ? game.getSingleplayerServer() : null;
        boolean remoteResume = metadata.complete() && connection != null
                && !connection.getConnection().isMemoryConnection()
                && !Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)
                && RingClientPayloadTransport.canSend(RingAtlasResumePayload.ID)
                && RingClientPayloadTransport.canSend(dev.ringworld.net.RingAtlasBatchReceipt.ID);
        var local = java.util.concurrent.CompletableFuture.<RingTerrainAtlas>completedFuture(null);
        if (server != null && connection != null && connection.getConnection().isMemoryConnection()
                && metadata.complete()
                && !Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)
                && !Boolean.getBoolean("ringworld.disableLocalAtlasSnapshot")) {
            // The server thread owns the live Atlas. Do not wait on it from the
            // render thread, or hold up a normal join if it is paused or closing.
            try {
                local = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    if (pendingAtlasInstall != install) return null;
                    var overworld = server.getLevel(Level.OVERWORLD);
                    if (overworld == null) return null;
                    var atlas = dev.ringworld.server.RingAtlasPregenerationService.atlas(overworld);
                    var snapshot = integratedAtlasInstall(current, metadata, atlas);
                    if (snapshot != null && pendingAtlasInstall == install) {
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
            if (pendingAtlasInstall != install) return;
            RingTerrainAtlas cached = snapshot;
            boolean interrupted = false;
            if (remoteResume && snapshot == null) {
                CACHE_WRITER.awaitPartial(cache);
                interrupted = Files.isRegularFile(RingAtlasCacheWriter.partialPath(cache));
            }
            try {
                if (snapshot == null && Files.exists(cache)) {
                    cached = remoteResume && !interrupted
                            ? RingTerrainAtlas.loadDownloadCandidate(cache, current, metadata.worldHash(),
                                    metadata.revision(), metadata.sampleStep(), metadata.contentFingerprint()).orElse(null)
                            : RingTerrainAtlas.loadMatchingCache(cache, current, metadata.worldHash(),
                                    metadata.revision(), metadata.sampleStep(), metadata.contentFingerprint()).orElse(null);
                }
            } catch (IOException exception) {
                RingWorldMod.LOGGER.warn("Ignoring invalid client RingWorld terrain cache {}", cache, exception);
            }
            if (pendingAtlasInstall != install) return;
            Partial partial;
            if (remoteResume && cached != null && !cached.isComplete()) {
                partial = preparePartial(cached);
                cached = null;
            } else {
                partial = interrupted && cached == null ? readPartial(cache, current, metadata) : null;
            }
            // Allocate the grid and initialize coverage only on the reader and only on a miss.
            RingTerrainAtlas result = cached != null ? cached
                    : new RingTerrainAtlas(current, metadata.worldHash(), metadata.sampleStep());
            client.execute(() -> {
                if (pendingAtlasInstall != install) return;
                pendingAtlasInstall = null;
                waitingForResumeCommit = remoteResume && !result.isComplete();
                terrainAtlas = result;
                terrainAtlasRevision++;
                RingWorldMod.LOGGER.info("RingWorld terrain atlas ready: {}/{} cached cells ({}%)",
                        result.presentCount(), result.cellCount(), Math.round(result.completion() * 1000.0) / 10.0);
                boolean complete = snapshot != null || metadata.complete() && result.isComplete()
                        && dev.ringworld.world.RingAtlasCacheIdentity.matches(metadata.revision(), metadata.contentFingerprint(),
                                result.revision(), result.contentFingerprint());
                RingWorldMod.LOGGER.info("[atlas-cache-identity] client revision={} content={} expected={} complete={}",
                        result.revision(), Long.toUnsignedString(result.contentFingerprint(), 16),
                        Long.toUnsignedString(metadata.contentFingerprint(), 16), complete);
                if (Boolean.getBoolean("ringworld.cacheIdentityTest"))
                    RingAtlasCacheIdentityTestClient.recordInstall(metadata, result, complete);
                if (partial != null) {
                    pendingResume = partial;
                    RingClientPayloadTransport.send(new RingAtlasResumePayload(metadata.worldHash(),
                            metadata.sampleStep(), metadata.columns(), metadata.rows(), partial.offer()));
                    return;
                }
                requestTiles.accept(complete);
            });
        }, reader);
    }

    // Only the owning server thread may advance the metadata identity. Disk
    // and network candidates must still match the announcement exactly.
    @Nullable
    static RingTerrainAtlas integratedAtlasInstall(RingGeometry geometry,
            RingTerrainAtlasMetadataPayload metadata, RingTerrainAtlas live) {
        long revision = live.revision();
        if (!metadata.complete() || revision < metadata.revision()
                || metadata.tileSize() != RingTerrainAtlas.TILE_SIZE
                || !RingTerrainAtlas.matchesGrid(geometry, metadata.sampleStep(), metadata.columns(), metadata.rows())) {
            return null;
        }
        long fingerprint = revision == metadata.revision()
                ? metadata.contentFingerprint() : live.contentFingerprint();
        return live.snapshotIfMatching(geometry, metadata.worldHash(), revision,
                metadata.sampleStep(), fingerprint).orElse(null);
    }

    @Nullable static Path terrainAtlasCachePath() { return terrainAtlasCachePath; }

    @Nullable
    private static Partial readPartial(Path cache, RingGeometry geometry, RingTerrainAtlasMetadataPayload metadata) {
        Path path = RingAtlasCacheWriter.partialPath(cache);
        if (!Files.isRegularFile(path)) return null;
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
        terrainAtlasDirty = terrainAtlasPendingRender = false;
        waitingForResumeCommit = true;
        terrainAtlasRevision++;
        RingClientPayloadTransport.send(new RingTerrainAtlasRequestPayload(atlas.worldHash(), 0L, false, 0L));
    }

    public static void applyTerrainAtlasTile(long worldHash, int tileX, int tileZ, byte[] data) {
        RingTerrainAtlas atlas = terrainAtlas;
        if (atlas == null || atlas.worldHash() != worldHash) return;
        pendingResume = null;
        try {
            boolean wasComplete = atlas.isComplete();
            if (atlas.applyTile(tileX, tileZ, data)) atlasChanged(atlas, wasComplete);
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
        terrainAtlasDirty = true;
        long now = System.currentTimeMillis();
        if (!terrainAtlasPendingRender) terrainAtlasPendingSinceMillis = now;
        terrainAtlasPendingRender = true;
        lastTerrainAtlasChangeMillis = now;
        // Force the first complete surface immediately. Later updates to
        // an already-complete atlas use the normal coalescing windows so
        // a dirty-tile burst cannot rebuild the full texture and mesh for
        // every packet.
        publishTerrainAtlasIfDue(becameComplete);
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
            boolean firstCommit = waitingForResumeCommit;
            if (firstCommit && (!atlas.isComplete() || revision < atlas.revision())) return;
            if (!atlas.commitRevision(revision) && !firstCommit) return;
            waitingForResumeCommit = false;
            terrainAtlasDirty = true;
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
            if (stage.wireValue() <= terrainPreviewStage) return;
            RingTerrainPreview decoded = RingTerrainPreview.decode(payload.data());
            if (decoded.worldHash() != payload.worldHash()) {
                RingWorldMod.LOGGER.warn(
                        "Rejected RingWorld terrain preview with mismatched world identity");
                return;
            }
            terrainPreview = decoded;
            terrainPreviewStage = stage.wireValue();
            terrainAtlasRevision++;
            RingWorldMod.LOGGER.info(
                    "RingWorld {} seed preview ready: {}x{} ({} compressed bytes)",
                    stage.logLabel(), decoded.columns(), decoded.rows(), payload.data().length);
        } catch (IOException | RuntimeException exception) {
            RingWorldMod.LOGGER.warn("Rejected invalid RingWorld terrain preview", exception);
        }
    }
    public static int terrainAtlasRevision() { return terrainAtlasRevision; }
    public static long terrainAtlasDurableRevision() {
        RingTerrainAtlas atlas = terrainAtlas;
        return atlas == null ? 0L : atlas.revision();
    }
    public static long serverAtlasWorldHash() { return serverAtlasWorldHash; }
    public static boolean hasServerAtlasWorldHash() { return hasServerAtlasWorldHash; }

    /** Raw teardown assertion; unlike {@link #geometry()}, this does not depend on the active level. */
    public static boolean sessionCleared() {
        return geometry == null
                && wallHeightBlocks == 0
                && surfaceReferenceY == 0
                && terrainNoiseMapping == 0
                && settingsFormatVersion == 0
                && wallStyle.equals(RingWallStyle.LEGACY)
                && outsideBuilding && !canControlBuilding && buildingSettingsUpdates == 0L
                && skyProfile.equals(RingSkyProfile.DEFAULT)
                && generationSettings.equals(RingWorldGenerationSettings.DEFAULT)
                && generatorSeed == 0L
                && layoutFingerprint == 0L
                && cameraPosition == null
                && cameraSeamCrossings == 0L
                && seamCorrectionPackets == 0L
                && terrainAtlas == null && pendingAtlasInstall == null
                && pendingResume == null && resumeRevision < 0L && !waitingForResumeCommit
                && terrainPreview == null
                && terrainPreviewStage == -1
                && serverAtlasWorldHash == 0L
                && !hasServerAtlasWorldHash
                && terrainAtlasCachePath == null
                && !terrainAtlasDirty
                && !terrainAtlasPendingRender
                && !CACHE_WRITER.hasReusableSnapshot();
    }

    /** Coalesces partial writes and waits for quiet tiles before copying a complete Atlas. */
    public static void saveTerrainAtlasIfDue(boolean force) {
        publishTerrainAtlasIfDue(force);
        saveTerrainAtlasCacheIfDue(force);
    }

    private static void saveTerrainAtlasCacheIfDue(boolean force) {
        if (terrainAtlasSave != null && terrainAtlasSave.isCompletedExceptionally()) {
            terrainAtlasDirty = true;
            terrainAtlasSave = null;
        }
        RingTerrainAtlas atlas = terrainAtlas;
        Path cache = terrainAtlasCachePath;
        if (!terrainAtlasDirty || atlas == null || cache == null) return;
        // Interrupted transfers have a private sibling. Never replace the durable file before verification.
        if (waitingForResumeCommit || resumeRevision >= 0L) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastTerrainAtlasSaveMillis < 10_000L) return;
        // A complete Atlas is already available from the server. Wait until
        // active tile changes settle before copying the whole client cache;
        // the forced disconnect save still captures the latest state.
        if (!force && atlas.isComplete() && now - lastTerrainAtlasChangeMillis < 10_000L) return;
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
        terrainAtlasDirty = false;
        lastTerrainAtlasSaveMillis = now;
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
        if (waitingForResumeCommit && batchSequence > 0
                && terrainAtlas != null && terrainAtlasCachePath != null && RingAtlasResume.canSave(terrainAtlas)) {
            int cells = terrainAtlas.presentCount();
            CACHE_WRITER.interrupted(terrainAtlasCachePath, terrainAtlas).whenComplete((ignored, error) -> {
                if (error == null) RingWorldMod.LOGGER.info("Saved interrupted Atlas with {} cells", cells);
                else RingWorldMod.LOGGER.warn("Could not save interrupted Atlas", error);
            });
        }
        configureNether(false);
        saveTerrainAtlasIfDue(true);
        CACHE_WRITER.discardReusableSnapshots();
        geometry = null;
        wallHeightBlocks = 0;
        surfaceReferenceY = 0;
        terrainNoiseMapping = 0;
        settingsFormatVersion = 0;
        wallStyle = RingWallStyle.LEGACY;
        skyProfile = RingSkyProfile.DEFAULT;
        outsideBuilding = true;
        canControlBuilding = false;
        buildingSettingsUpdates = 0L;
        generationSettings = RingWorldGenerationSettings.DEFAULT;
        layoutFingerprint = 0L;
        generatorSeed = 0L;
        cameraPosition = null;
        cameraSeamCrossings = 0;
        seamCorrectionPackets = 0;
        terrainAtlas = null;
        batchStream = batchSequence = 0;
        pendingResume = null;
        resumeRevision = -1L;
        waitingForResumeCommit = false;
        pendingAtlasInstall = null;
        terrainPreview = null;
        terrainPreviewStage = -1;
        serverAtlasWorldHash = 0L;
        hasServerAtlasWorldHash = false;
        terrainAtlasCachePath = null;
        // Queued immutable snapshots retain their own paths and finish in order.
        // Their completions must never mark a later session dirty.
        terrainAtlasSave = null;
        terrainAtlasDirty = false;
        terrainAtlasPendingRender = false;
        lastTerrainAtlasSaveMillis = 0L;
        lastTerrainAtlasPublishMillis = 0L;
        terrainAtlasPendingSinceMillis = 0L;
        lastTerrainAtlasChangeMillis = 0L;
        terrainAtlasRevision++;
    }
}
