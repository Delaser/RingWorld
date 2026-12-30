package dev.ringworld.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.client.RingClientLodTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingWaterColor;
import dev.ringworld.world.RingDimensionReport;
import dev.ringworld.world.RingRenderProfile;
import dev.ringworld.world.RingSurfaceLod;
import dev.ringworld.world.RingSurfaceBuildSnapshot;
import dev.ringworld.world.RingSurfaceMesh;
import dev.ringworld.world.RingSurfaceRowUpdates;
import dev.ringworld.client.compat.DhAtlasSupport;
import dev.ringworld.world.RingSurfaceMeshBytes;
import dev.ringworld.world.RingSurfaceMeshRefreshPolicy;
import dev.ringworld.world.RingSurfaceGenerationFog;
import dev.ringworld.world.RingSurfaceMorph;
import dev.ringworld.world.RingSurfacePlaceholder;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingAtlasFidelity;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingWallShaderStyle;
import dev.ringworld.world.RingStreamingProxyCoverage;
import org.joml.Matrix4f;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/**
 * Static, texture-backed representation of the generated surface.
 *
 * <p>The mesh lives at the ring's real physical radius. Its texture U axis is
 * canonical circumference X and repeats exactly at X=0, while V is the finite
 * width. Player movement changes one model transform; it never rebuilds the
 * mesh or allocates distant vanilla chunk sections.</p>
 */
public final class RingSurfaceTextureRenderer {
    private static ShaderInstance shader;
    private static RingSurfaceGpu.GpuMesh vertexBuffer;
    private static int vertexCount;
    private static AtlasTexture surfaceTexture;
    private static AtlasTexture previousSurfaceTexture;
    private static RingSurfaceRowUpdates.Level[] surfaceHashes;
    private static RingSurfaceRowUpdates.Level[] previousHashes;
    private static AtlasTexture spareTexture;
    private static RingSurfaceRowUpdates.Level[] spareHashes;
    private static int spareWidth, previousWidth;
    private static float surfaceCompletion;
    private static float previousSurfaceCompletion;
    private static float surfaceFog;
    private static float previousSurfaceFog;
    /**
     * Exact dynamic reveal envelope used by the proxy drawn after section
     * setup and immediately before live terrain in 1.21.1.
     */
    private static float legacyProxyRevealScale = 1.0F;
    private static float legacyProxyVisibleCompletion = 1.0F;
    private static float legacyProxyGenerationFog;
    private static boolean legacyProxyDrawnThisFrame;
    private static float legacyStreamingFadeStartBlocks;
    private static float legacyStreamingOpaqueFromBlocks;
    private static boolean legacyStreamingWindowComplete;
    private static ClientLevel streamingCoverageLevel;
    private static int streamingCoverageCameraChunkX = Integer.MIN_VALUE;
    private static int streamingCoverageCameraChunkZ = Integer.MIN_VALUE;
    private static int streamingCoverageEffectiveChunks = -1;
    private static int streamingCoverageLoadedChunkCount = -1;
    private static LevelChunk[] streamingCoverageChunkIdentities = new LevelChunk[0];
    private static LevelChunk[] streamingCoverageObservedChunkIdentities =
            new LevelChunk[0];
    private static long streamingCoverageEvaluatedGameTime = Long.MIN_VALUE;
    private static int streamingCoverageReadyObservations;
    private static boolean streamingCoverageTransferPending;
    private static boolean streamingCoverageComplete;
    private static long textureMorphStartedNanos;
    private static RingGeometry bufferedGeometry;
    private static long bufferedWorldHash;
    private static int bufferedAtlasRevision = -1;
    private static boolean bufferedMeshDetailed;
    private static RingSurfaceMeshRefreshPolicy.Preview bufferedPreview;
    private static RingSurfaceMeshBytes bufferedMeshIdentity;
    private static long bufferedMeshHeightFingerprint =
            RingSurfaceBuildSnapshot.NO_DETAILED_HEIGHT_FINGERPRINT;
    private static long projectionDiagnosticWorldHash = Long.MIN_VALUE;
    private static int textureColumns;
    private static int textureRows;
    private static CompletableFuture<TextureBuild> pendingTextureBuild;
    private static StagedTextureBuild stagedTextureBuild;
    private static RingSurfaceStaging staging;
    private static volatile long textureBuildGeneration;
    // Serial even across clear/reload: abandoned jobs cannot multiply peak native allocations.
    private static final RingSurfaceWorker BUILD_WORKER = new RingSurfaceWorker();
    private static final RingVoxelWindow VOXELS = new RingVoxelWindow(BUILD_WORKER);

    private RingSurfaceTextureRenderer() { }

    private static ShaderInstance starShader;

    public static void installStarShader(ShaderInstance loadedShader) { starShader = loadedShader; }
    public static ShaderInstance starShader() { return starShader; }

    /** Loader adapters install the 1.21.1 core shader during resource reload. */
    public static void installShader(ShaderInstance loadedShader) {
        if (shader != null && shader != loadedShader) clear();
        shader = loadedShader;
    }

    public static void render(PoseStack matrices, RingGeometry geometry, Vec3 camera,
                              float rain) {
        beginLegacyProxyFrame();
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getFluidInCamera()
                == net.minecraft.world.level.material.FogType.WATER) return;
        RingTerrainAtlas atlas = DhAtlasSupport.select();
        // Never fall through to buffers left by another world while the
        // current world's atlas is absent or has no trustworthy cells. Session
        // callbacks normally destroy those resources; this guard makes the
        // world-hash boundary authoritative even if a callback is missed.
        if (atlas == null) return;
        long resourceStarted = System.nanoTime();
        if (RingClientLodTuning.quality() == dev.ringworld.world.RingLodQuality.ULTRA
                && atlas == ClientRingState.terrainAtlas()) VOXELS.prime(atlas, camera);
        ensureResources(geometry, atlas);
        flagRenderStall("surface resource update (including allocation/release)", resourceStarted);
        if (!geometry.equals(bufferedGeometry) || atlas.worldHash() != bufferedWorldHash
                || shader == null || vertexBuffer == null
                || surfaceTexture == null || vertexCount == 0) return;

        Minecraft client = Minecraft.getInstance();
        float textureMorph = updateTextureMorph(System.nanoTime());
        float visibleCompletion = previousSurfaceTexture == null
                ? surfaceCompletion
                : previousSurfaceCompletion
                        + (surfaceCompletion - previousSurfaceCompletion) * textureMorph;
        float generationFog = RingSurfaceGenerationFog.transition(
                previousSurfaceFog, surfaceFog, textureMorph);
        legacyProxyVisibleCompletion = visibleCompletion;
        legacyProxyGenerationFog = generationFog;
        legacyProxyRevealScale = dev.ringworld.world.RingSurfaceWeather.reveal(rain)
                * (1.0F - Mth.clamp(generationFog, 0.0F, 1.0F));
        if (projectionDiagnosticWorldHash != atlas.worldHash()) {
            projectionDiagnosticWorldHash = atlas.worldHash();
            double oppositeSurfaceDistance =
                    geometry.oppositeReferenceSurfaceDistance(camera.y);
            double oppositeWidthEdgeDistance =
                    geometry.maximumReferenceSurfaceDistance(camera.y, camera.z);
            float vanillaFarPlane = client.options.getEffectiveRenderDistance() * 64.0F;
            RingWorldMod.LOGGER.info(
                    "Ring proxy projection: level far plane={} blocks, radial-up opposite "
                            + "surface={} blocks, far width edge={} blocks; "
                            + "sky-depth compression required={}",
                    String.format(java.util.Locale.ROOT, "%.2f", vanillaFarPlane),
                    String.format(java.util.Locale.ROOT, "%.2f", oppositeSurfaceDistance),
                    String.format(java.util.Locale.ROOT, "%.2f", oppositeWidthEdgeDistance),
                    oppositeWidthEdgeDistance > vanillaFarPlane);
        }

        Matrix4f modelView = new Matrix4f(matrices.last().pose());
        // Private GPU positions are intrinsic; the shader applies the same
        // camera-local projection as live terrain, without an ambiguous inverse.
        int effectiveChunks = client.options.getEffectiveRenderDistance();
        int cameraChunkX = Mth.floor(camera.x) >> 4;
        int cameraChunkZ = Mth.floor(camera.z) >> 4;
        legacyStreamingWindowComplete = hasCompleteDrawableWindow(
                client, geometry, camera, cameraChunkX, cameraChunkZ,
                effectiveChunks);
        RingStreamingProxyCoverage.Span streamingCoverage =
                RingStreamingProxyCoverage.span(
                        effectiveChunks, legacyStreamingWindowComplete);
        legacyStreamingFadeStartBlocks = (float)streamingCoverage.fadeStartBlocks();
        legacyStreamingOpaqueFromBlocks = (float)streamingCoverage.opaqueFromBlocks();
        shader.safeGetUniform("RingWorldAtlasContrast").set(dev.ringworld.client.RingAtlasContrast.strength());
        shader.safeGetUniform("RingWorldLayerBand").set(dev.ringworld.world.RingLayerBand.bandWidth());
        // The CPU Atlas can complete several frames before its GPU mesh replaces the preview.
        // Leave the previous bounds in force through texture-only uploads.
        if (bufferedPreview != null && bufferedPreview.needsBacking(
                legacyStreamingWindowComplete, camera.y, camera.z)) {
            double radius = RingDistortionTuning.enabled()
                    ? RingDistortionTuning.projection(geometry, camera).referenceRadius() : geometry.radius();
            shader.safeGetUniform("RingWorldPreviewRim").set(
                    (float)bufferedPreview.floorY(), bufferedPreview.chordScale(radius));
        } else {
            shader.safeGetUniform("RingWorldPreviewRim").set(0.0F, 0.0F);
        }
        Uniform legacyStreaming = shader.getUniform("RingWorldLegacyStreaming");
        if (legacyStreaming != null) {
            legacyStreaming.set(
                    legacyStreamingFadeStartBlocks, legacyStreamingOpaqueFromBlocks);
        }

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, surfaceTexture.getId());
        RenderSystem.setShaderTexture(3, wallTexture == null ? surfaceTexture.getId() : wallTexture.getId());
        RenderSystem.setShaderTexture(1,
                previousSurfaceTexture == null
                        ? surfaceTexture.getId() : previousSurfaceTexture.getId());
        // Unit two is Minecraft's live lightmap, preserving time, weather,
        // gamma, lightning, darkness, and night vision for atlas terrain.
        client.gameRenderer.lightTexture().turnOnLightLayer();
        // The Atlas draw uploads the current RenderSystem colour just
        // before applying the shader. ColorModulator is replaced there from
        // RenderSystem state, so publish backdrop id, clear-weather fraction, texture morph,
        // and generation fog through that authoritative path.
        float[] previousShaderColor = RenderSystem.getShaderColor();
        float previousRed = previousShaderColor[0];
        float previousGreen = previousShaderColor[1];
        float previousBlue = previousShaderColor[2];
        float previousAlpha = previousShaderColor[3];
        try {
            RenderSystem.setShaderColor(
                    ClientRingState.skyProfile().backdrop().id(),
                    1.0F - rain, textureMorph, generationFog);
            // Terrain renders later in this same frame. Publish ownership only
            // once every resource and shader needed by the underlay is valid;
            // until then its fragment shaders keep live chunks fully opaque.
            legacyProxyDrawnThisFrame = true;
            vertexBuffer.draw(modelView, RenderSystem.getProjectionMatrix(), shader,
                    camera.x, geometry.circumferenceBlocks(), effectiveChunks,
                    VOXELS.prepare(camera, modelView, RenderSystem.getProjectionMatrix(), RingDistortionTuning.enabled()));
        } finally {
            RenderSystem.setShaderColor(
                    previousRed, previousGreen, previousBlue, previousAlpha);
            client.gameRenderer.lightTexture().turnOffLightLayer();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
        }
    }

    private static AtlasTexture wallTexture;
    private static RingWallTexture.ContentKey bufferedWallKey;

    private static void ensureResources(RingGeometry geometry, RingTerrainAtlas atlas) {
        if (atlas == null) return;
        int revision = DhAtlasSupport.revision();
        boolean sameAtlas = geometry.equals(bufferedGeometry)
                && atlas.worldHash() == bufferedWorldHash;
        if (sameAtlas
                && revision == bufferedAtlasRevision
                && vertexBuffer != null && surfaceTexture != null) return;

        RingSurfaceBuildSnapshot buildSnapshot = finishOrScheduleTextureBuild(
                geometry, atlas, revision);
        if (buildSnapshot == null) return;
        RingTerrainAtlas builtAtlas = buildSnapshot.atlas();
        boolean detailed = builtAtlas.isComplete();
        if (RingClientLodTuning.quality() == dev.ringworld.world.RingLodQuality.ULTRA
                && atlas == ClientRingState.terrainAtlas()) {
            VOXELS.source(builtAtlas, ClientRingState.wallStyle().thicknessBlocks());
        } else VOXELS.clear();
        bufferedGeometry = geometry;
        bufferedWorldHash = builtAtlas.worldHash();
        bufferedAtlasRevision = buildSnapshot.renderRevision();
        RingWorldMod.LOGGER.info(
                "Textured ring surface ready: {}x{} source atlas expanded to {}x{} GPU texture, "
                        + "{} vertices, {} cells ({}%), mesh={}",
                builtAtlas.columns(), builtAtlas.rows(), textureColumns, textureRows,
                vertexCount, builtAtlas.presentCount(),
                Math.round(builtAtlas.completion() * 1000.0) / 10.0,
                detailed ? "terrain-height" : "progressive-reference-height");
    }

    /**
     * Returns the immutable atlas whose pixels were just uploaded, or null
     * while a build is pending. Callers must use the returned atlas for any
     * matching detailed mesh rather than sampling the live atlas again.
     */
    private static RingSurfaceBuildSnapshot finishOrScheduleTextureBuild(RingGeometry geometry,
                                                                          RingTerrainAtlas atlas,
                                                                          int revision) {
        if (stagedTextureBuild != null) {
            StagedTextureBuild staged = stagedTextureBuild;
            if (!canPublishTextureBuild(staged.build(), geometry, atlas, revision)) {
                stagedTextureBuild = null;
                staged.close();
                scheduleTextureBuild(geometry, atlas, revision);
                return null;
            }
            try {
                if (!staged.advance()) return null;
                stagedTextureBuild = null;
                try (staged) {
                    return publishTextureBuild(staged);
                }
            } catch (RuntimeException | Error failure) {
                if (stagedTextureBuild != null) {
                    stagedTextureBuild = null;
                    staged.close();
                }
                throw failure;
            }
        }
        if (pendingTextureBuild != null) {
            if (!pendingTextureBuild.isDone()) return null;
            TextureBuild build;
            try {
                build = pendingTextureBuild.join();
            } catch (RuntimeException exception) {
                RingWorldMod.LOGGER.error("Could not build RingWorld surface texture", exception);
                pendingTextureBuild = null;
                return null;
            }
            pendingTextureBuild = null;
            if (canPublishTextureBuild(build, geometry, atlas, revision)) {
                try {
                    stagedTextureBuild = new StagedTextureBuild(build);
                } catch (RuntimeException | Error failure) {
                    BUILD_WORKER.release(build::close);
                    throw failure;
                }
                return null;
            }
            BUILD_WORKER.release(build::close);
        }

        scheduleTextureBuild(geometry, atlas, revision);
        return null;
    }

    private static boolean canPublishTextureBuild(TextureBuild build, RingGeometry geometry,
                                                  RingTerrainAtlas atlas, int revision) {
        return build.images().generation() == textureBuildGeneration
                && build.snapshot().canPublish(geometry, atlas.worldHash(), revision,
                        geometry.equals(bufferedGeometry) && atlas.worldHash() == bufferedWorldHash
                                ? bufferedAtlasRevision : -1);
    }

    private static RingSurfaceBuildSnapshot publishTextureBuild(StagedTextureBuild staged) {
        TextureBuild build = staged.build;
        boolean sameAtlas = build.snapshot().atlas().geometry().equals(bufferedGeometry)
                && build.snapshot().atlas().worldHash() == bufferedWorldHash;
        if (staged.upload == null && build.meshIdentity() != null
                && !build.meshIdentity().canReuse(sameAtlas, vertexBuffer != null, bufferedMeshIdentity))
            throw new IllegalStateException("reused surface mesh lost its GPU ownership");
        if (staged.wall != null) {
            if (wallTexture != null) wallTexture.close();
            wallTexture = staged.wall.take();
            bufferedWallKey = build.wallKey();
        }
        float completion = (float)build.snapshot().atlas().completion();
        if (staged.surface != null) {
            retirePreviousSurface();
            previousSurfaceTexture = surfaceTexture;
            previousHashes = surfaceHashes;
            previousWidth = textureColumns;
            previousSurfaceCompletion = previousSurfaceTexture == null ? completion : surfaceCompletion;
            previousSurfaceFog = previousSurfaceTexture == null ? build.fog() : surfaceFog;
            surfaceTexture = staged.surface.take();
            surfaceHashes = build.images().hashes();
            textureMorphStartedNanos = previousSurfaceTexture == null ? 0L : System.nanoTime();
        }
        textureColumns = build.images().columns();
        textureRows = build.images().rows();
        surfaceCompletion = completion;
        surfaceFog = build.fog();
        if (staged.upload != null) {
            if (vertexBuffer != null) vertexBuffer.close();
            vertexBuffer = staged.upload.take();
            vertexCount = build.mesh().vertexCount();
        }
        if (build.meshIdentity() != null) {
            bufferedMeshDetailed = build.snapshot().atlas().isComplete();
            bufferedMeshHeightFingerprint = build.snapshot().heightFingerprint();
            bufferedMeshIdentity = build.meshIdentity();
            bufferedPreview = build.preview();
        }
        return build.snapshot();
    }

    private static void scheduleTextureBuild(RingGeometry geometry, RingTerrainAtlas atlas, int revision) {
        var quality = RingClientLodTuning.quality();
        long snapshotStarted = System.nanoTime();
        if (staging == null) staging = new RingSurfaceStaging();
        RingSurfaceStaging owner = staging;
        // A retained incremental frame owns its COW page table. Never refill
        // a previously published snapshot while preparing the next revision.
        RingTerrainAtlas snapshot = atlas.snapshot();
        flagRenderStall("Atlas snapshot copy", snapshotStarted);
        RingRenderProfile profile = RingClientLodTuning.profile(geometry, 16.0,
                ClientRingState.generationSettings().atlasFidelity());
        RingSurfaceBuildSnapshot buildSnapshot = new RingSurfaceBuildSnapshot(snapshot, revision);
        long generation = textureBuildGeneration;
        Minecraft client = Minecraft.getInstance();
        int worldBottomY = client.level == null ? RingDimensionReport.VANILLA_OVERWORLD_BOTTOM_Y
                : client.level.getMinBuildHeight();
        double displayY = RingSurfaceMeshRefreshPolicy.displayReferenceY(
                snapshot.isComplete(), ClientRingState.surfaceReferenceY(),
                client.level == null ? Integer.MIN_VALUE : client.level.getSeaLevel());
        MeshInputs meshInputs = new MeshInputs(displayY,
                worldBottomY + ClientRingState.wallHeightBlocks(), ClientRingState.wallHeightBlocks(),
                ClientRingState.wallStyle().thicknessBlocks(),
                RingWallShaderStyle.encode(ClientRingState.wallStyle(), ClientRingState.generatorSeed(), client.level),
                geometry.equals(bufferedGeometry) && atlas.worldHash() == bufferedWorldHash,
                vertexBuffer != null, bufferedMeshDetailed, bufferedMeshHeightFingerprint, bufferedMeshIdentity,
                ClientRingState.wallStyle(), ClientRingState.generatorSeed(),
                worldBottomY,
                RingWallShaderStyle.paletteColors(ClientRingState.wallStyle(), state -> RingWallMaterialColors.color(state, client.level)), bufferedWallKey,
                vertexBuffer == null ? null : vertexBuffer.plan);
        RingTerrainPreview preview = ClientRingState.terrainPreview();
        pendingTextureBuild = CompletableFuture.supplyAsync(
                () -> buildTexture(buildSnapshot, generation, profile, quality, meshInputs, preview, owner), BUILD_WORKER);
    }

    /** Runs entirely on the existing texture worker, including the complete-only hash scan. */
    private static TextureBuild buildTexture(RingSurfaceBuildSnapshot sourceSnapshot,
                                             long generation, RingRenderProfile profile,
                                             dev.ringworld.world.RingLodQuality quality,
                                             MeshInputs inputs, RingTerrainPreview preview,
                                             RingSurfaceStaging owner) {
        if (generation != textureBuildGeneration) throw new java.util.concurrent.CancellationException("obsolete surface job");
        RingTerrainAtlas source = sourceSnapshot.atlas();
        int width = source.isComplete() ? profile.textureColumns()
                : Math.min(Math.max(source.columns(), preview == null ? 0 : preview.columns()), profile.textureColumns());
        int height = source.isComplete() ? profile.textureRows()
                : Math.min(Math.max(source.rows(), preview == null ? 0 : preview.rows()), profile.textureRows());
        var frame = owner.work.prepareDisplay(source, quality, width, height, preview);
        var preparedSnapshot = owner.work.prepareMeshSnapshot(frame, sourceSnapshot.renderRevision(),
                inputs.savedStyle().thicknessBlocks());
        RingTerrainAtlas atlas = preparedSnapshot.atlas();
        long meshStarted = System.nanoTime();
        RingSurfaceGpu.PackedMesh packed = null;
        RingSurfaceMeshBytes meshIdentity = null;
        NativeImage[] wallImages = null;
        RingWallTexture.ContentKey wallKey = null;
        try {
            if (RingSurfaceMeshRefreshPolicy.shouldRebuild(inputs.sameAtlas(), inputs.hasMesh(),
                    atlas.isComplete(), inputs.detailed(), preparedSnapshot.heightFingerprint(), inputs.fingerprint())) {
                int row = Math.min(atlas.rows(), profile.widthBands()) * 6;
                int page = Math.max(1, 147456 / row) * row;
                var prior = inputs.sameAtlas() ? inputs.displayed() : null;
                RingSurfaceMesh.Mesh mesh = RingSurfaceMesh.build(atlas.geometry(), atlas, atlas.isComplete(),
                        inputs.referenceY(), inputs.wallTopY(), inputs.wallHeightBlocks(),
                        inputs.savedStyle(), inputs.seed(), profile, quality.usesSplitSurface(),
                        owner.work.meshInput(frame, page, inputs.wallStyle().vertexArgb(),
                                prior == null ? null : prior.patch));
                packed = RingSurfaceGpu.packMesh(mesh, inputs.wallStyle().vertexArgb(), page, prior);
                if (Boolean.getBoolean("ringworld.profileSurfaceBuilds")) {
                    RingWorldMod.LOGGER.info("Atlas prepared {} of {} vertices, retained {} pages, refreshed {} texels",
                            mesh.packedVertexCount(), mesh.vertexCount(), mesh.patch().skippedPages(), frame.updatedTexels());
                }
                meshIdentity = packed.identity();
                // A changed full-Atlas key can concern cells outside the mesh's
                // sampled lattice. Preserve every emitted vertex/material bit,
                // but avoid replacing a GPU buffer with the same packed bytes.
                if (meshIdentity.canReuse(inputs.sameAtlas(), inputs.hasMesh(), inputs.meshIdentity())) {
                    packed.close();
                    packed = null;
                }
                int wallColumns = Math.min(16384, profile.textureColumns());
                wallKey = RingWallTexture.contentKey(atlas, inputs.savedStyle(), inputs.seed(),
                        inputs.bottomY(), inputs.wallTopY(), wallColumns, inputs.palette());
                wallImages = wallKey.equals(inputs.previousWallKey()) ? null : RingWallTexture.buildMipmapped(atlas, inputs.savedStyle(), inputs.seed(),
                        inputs.bottomY(), inputs.wallTopY(), wallColumns, inputs.palette(),
                        () -> generation != textureBuildGeneration);
            }
            if (Boolean.getBoolean("ringworld.profileSurfaceBuilds") && packed != null) {
                RingWorldMod.LOGGER.info("RingWorld surface worker: mesh construction/packing took {} ms ({} vertices)",
                        (System.nanoTime() - meshStarted) / 1_000_000.0, packed.vertexCount());
            }
            if (generation != textureBuildGeneration) throw new java.util.concurrent.CancellationException("obsolete surface job");
            return new TextureBuild(preparedSnapshot,
                    RingSurfaceGenerationFog.amount(source.completion(), preview != null),
                    owner.build(frame, width, height, generation, () -> generation != textureBuildGeneration), packed, inputs.wallStyle(), wallImages, wallKey, meshIdentity,
                    meshIdentity == null ? null : RingSurfaceMeshRefreshPolicy.preview(
                            atlas.geometry(), atlas.isComplete(), inputs.referenceY(), inputs.wallThickness()));
        } catch (RuntimeException | Error exception) {
            if (packed != null) packed.close();
            if (wallImages != null) for (NativeImage image : wallImages) image.close();
            throw exception;
        }
    }

    /**
     * Fails closed at the head of every RingWorld level frame. A blocked sky
     * path (for example lava or blindness) skips the later Atlas proxy draw,
     * while live terrain still renders and must therefore stay opaque.
     */
    public static void beginLegacyProxyFrame() {
        if (staging != null) staging.expire(System.nanoTime(), BUILD_WORKER);
        legacyProxyRevealScale = 0.0F;
        legacyProxyVisibleCompletion = 0.0F;
        legacyProxyGenerationFog = RingSurfaceGenerationFog.amount(0.0F);
        legacyProxyDrawnThisFrame = false;
        legacyStreamingFadeStartBlocks = 0.0F;
        legacyStreamingOpaqueFromBlocks = 0.0F;
        legacyStreamingWindowComplete = false;
    }

    private static boolean hasCompleteDrawableWindow(
            Minecraft client, RingGeometry geometry, Vec3 cameraPosition,
            int cameraChunkX, int cameraChunkZ, int effectiveChunks) {
        if (client.level == null) {
            invalidateStreamingCoverageProof();
            return false;
        }
        RingRenderProfile profile = RingRenderProfile.create(
                geometry, effectiveChunks * 16.0);
        // Queue-empty alone does not prove that the current drawable list has
        // compiled buffers. The proxy is invoked after setupRender and
        // compileSections but before terrain, so this bridge checks the exact
        // sections the live layers will draw in this frame. Dirty rebuilds
        // retain a compiled buffer and therefore keep the settled no-op stable.
        boolean currentViewSectionsCompiled =
                client.levelRenderer instanceof RingDrawableSectionView sectionView
                        && sectionView.ringworld$hasCompiledSectionsInsideProxyHole(
                                geometry, cameraPosition, effectiveChunks,
                                profile.proxyFadeStartBlocks());
        if (!currentViewSectionsCompiled) {
            streamingCoverageReadyObservations = 0;
            streamingCoverageTransferPending = false;
            streamingCoverageComplete = false;
            return false;
        }
        int loadedChunkCount = client.level.getChunkSource().getLoadedChunksCount();
        long gameTime = client.level.getGameTime();
        int previousCameraChunkX = streamingCoverageCameraChunkX;
        int previousCameraChunkZ = streamingCoverageCameraChunkZ;
        boolean sameLevelRadius = streamingCoverageLevel == client.level
                && streamingCoverageEffectiveChunks == effectiveChunks;
        boolean sameChart = sameLevelRadius
                && previousCameraChunkX == cameraChunkX
                && previousCameraChunkZ == cameraChunkZ;
        boolean adjacentChart = sameLevelRadius && !sameChart
                && Math.abs(previousCameraChunkX - cameraChunkX) <= 1
                && Math.abs(previousCameraChunkZ - cameraChunkZ) <= 1;
        boolean sameWindow = sameChart
                && streamingCoverageLoadedChunkCount == loadedChunkCount;
        // Render can run several times per client tick. Scan the complete
        // vanilla-shaped finite-band window at most once per tick. A count
        // change forces an immediate scan; a later tick also compares every
        // required LevelChunk identity, so a balanced unload/replacement
        // cannot inherit proof merely because the count stayed unchanged.
        if (sameWindow && streamingCoverageEvaluatedGameTime == gameTime) {
            return streamingCoverageComplete;
        }
        int diameter = effectiveChunks * 2 + 1;
        int identitySlots = diameter * diameter;
        if (streamingCoverageChunkIdentities.length != identitySlots
                || streamingCoverageObservedChunkIdentities.length != identitySlots) {
            streamingCoverageChunkIdentities = new LevelChunk[identitySlots];
            streamingCoverageObservedChunkIdentities = new LevelChunk[identitySlots];
            sameLevelRadius = false;
            sameChart = false;
            adjacentChart = false;
        }
        boolean identitiesMatch = sameChart;
        boolean intersectionIdentitiesMatch = adjacentChart;
        boolean loadedWindowComplete = true;
        int identityIndex = 0;
        for (int chunkX = cameraChunkX - effectiveChunks;
             chunkX <= cameraChunkX + effectiveChunks; chunkX++) {
            for (int chunkZ = cameraChunkZ - effectiveChunks;
                 chunkZ <= cameraChunkZ + effectiveChunks; chunkZ++) {
                boolean required = ChunkTrackingView.isInViewDistance(
                        cameraChunkX, cameraChunkZ, effectiveChunks, chunkX, chunkZ)
                        && !geometry.isExteriorChunkZ(chunkZ);
                LevelChunk chunk = required
                        ? client.level.getChunkSource().getChunk(
                                chunkX, chunkZ, ChunkStatus.FULL, false)
                        : null;
                streamingCoverageObservedChunkIdentities[identityIndex] = chunk;
                if (required && chunk == null) {
                    loadedWindowComplete = false;
                }
                if (identitiesMatch
                        && streamingCoverageChunkIdentities[identityIndex] != chunk) {
                    identitiesMatch = false;
                }
                if (intersectionIdentitiesMatch && required
                        && ChunkTrackingView.isInViewDistance(
                                previousCameraChunkX, previousCameraChunkZ,
                                effectiveChunks, chunkX, chunkZ)
                        && previousStreamingChunkIdentity(
                                chunkX, chunkZ, previousCameraChunkX,
                                previousCameraChunkZ, effectiveChunks) != chunk) {
                    intersectionIdentitiesMatch = false;
                }
                identityIndex++;
            }
        }
        // First ownership still needs two distinct client-tick observations
        // of the same exact chunks with an empty compile queue. An asynchronous
        // graph reset can temporarily expose an empty drawable list before its
        // replacement is installed, and that moment must not make proof sticky.
        // Once proven, an ordinary dirty-section rebuild retains its previous
        // vertex buffer and must not flash the emergency Atlas underlay through
        // foliage/water.
        boolean retainedProof = sameChart && identitiesMatch
                && streamingCoverageComplete;
        boolean adjacentTransfer = streamingCoverageComplete
                && !streamingCoverageTransferPending
                && adjacentChart && intersectionIdentitiesMatch
                && loadedWindowComplete
                && RingStreamingProxyCoverage.coversAdjacentNewFringe(
                        effectiveChunks, profile.proxyFadeStartBlocks());
        int readyObservations;
        boolean transferPending;
        boolean complete;
        if (retainedProof) {
            readyObservations = streamingCoverageReadyObservations;
            transferPending = streamingCoverageTransferPending;
            complete = true;
            if (transferPending) {
                if (loadedWindowComplete
                        && client.levelRenderer.hasRenderedAllSections()) {
                    readyObservations = streamingCoverageEvaluatedGameTime == gameTime
                            ? readyObservations
                            : Math.min(2, readyObservations + 1);
                } else {
                    readyObservations = 0;
                }
                transferPending = readyObservations < 2;
            } else {
                readyObservations = 2;
            }
        } else if (adjacentTransfer) {
            // Only the new outer fringe lacks the old proof. Experiment 19 is
            // already opaque there, so keep the near no-op while post-render
            // discovery earns a fresh exact-window proof. Do not transfer a
            // second time until two queue-empty ticks confirm that fringe.
            readyObservations = 0;
            transferPending = true;
            complete = true;
        } else if (loadedWindowComplete
                && client.levelRenderer.hasRenderedAllSections()) {
            readyObservations = sameChart && identitiesMatch
                    && streamingCoverageReadyObservations > 0
                    ? streamingCoverageEvaluatedGameTime == gameTime
                            ? streamingCoverageReadyObservations
                            : Math.min(2, streamingCoverageReadyObservations + 1)
                    : 1;
            transferPending = false;
            complete = readyObservations >= 2;
        } else {
            readyObservations = 0;
            transferPending = false;
            complete = false;
        }
        LevelChunk[] previousIdentities = streamingCoverageChunkIdentities;
        streamingCoverageChunkIdentities = streamingCoverageObservedChunkIdentities;
        streamingCoverageObservedChunkIdentities = previousIdentities;
        streamingCoverageLevel = client.level;
        streamingCoverageCameraChunkX = cameraChunkX;
        streamingCoverageCameraChunkZ = cameraChunkZ;
        streamingCoverageEffectiveChunks = effectiveChunks;
        streamingCoverageLoadedChunkCount = loadedChunkCount;
        streamingCoverageEvaluatedGameTime = gameTime;
        streamingCoverageReadyObservations = readyObservations;
        streamingCoverageTransferPending = transferPending;
        streamingCoverageComplete = complete;
        return complete;
    }

    private static LevelChunk previousStreamingChunkIdentity(
            int chunkX, int chunkZ, int cameraChunkX, int cameraChunkZ,
            int effectiveChunks) {
        int diameter = effectiveChunks * 2 + 1;
        int localX = chunkX - (cameraChunkX - effectiveChunks);
        int localZ = chunkZ - (cameraChunkZ - effectiveChunks);
        if (localX < 0 || localX >= diameter || localZ < 0 || localZ >= diameter) {
            return null;
        }
        return streamingCoverageChunkIdentities[localX * diameter + localZ];
    }

    private static void invalidateStreamingCoverageProof() {
        streamingCoverageLevel = null;
        streamingCoverageCameraChunkX = Integer.MIN_VALUE;
        streamingCoverageCameraChunkZ = Integer.MIN_VALUE;
        streamingCoverageEffectiveChunks = -1;
        streamingCoverageLoadedChunkCount = -1;
        streamingCoverageChunkIdentities = new LevelChunk[0];
        streamingCoverageObservedChunkIdentities = new LevelChunk[0];
        streamingCoverageEvaluatedGameTime = Long.MIN_VALUE;
        streamingCoverageReadyObservations = 0;
        streamingCoverageTransferPending = false;
        streamingCoverageComplete = false;
    }

    private static float updateTextureMorph(long nowNanos) {
        if (previousSurfaceTexture == null || textureMorphStartedNanos == 0L) return 1.0F;
        float progress = RingSurfaceMorph.progress(nowNanos - textureMorphStartedNanos);
        if (progress >= 1.0F) {
            retirePreviousSurface();
            textureMorphStartedNanos = 0L;
        }
        return progress;
    }

    /** Native texture images plus their immutable source content. */
    private record TextureBuild(RingSurfaceBuildSnapshot snapshot, float fog,
                                RingSurfaceStaging.Images images, RingSurfaceGpu.PackedMesh mesh,
                                RingWallShaderStyle.Encoded wallStyle, NativeImage[] wallImages, RingWallTexture.ContentKey wallKey,
                                RingSurfaceMeshBytes meshIdentity,
                                RingSurfaceMeshRefreshPolicy.Preview preview) implements AutoCloseable {
        @Override
        public void close() {
            try { images.close(); } finally {
                try { if (mesh != null) mesh.close(); } finally {
                    if (wallImages != null) for (NativeImage image : wallImages) image.close();
                }
            }
        }
    }

    /** Render-thread ownership of a prepared but not yet visible replacement. */
    private static final class StagedTextureBuild implements AutoCloseable {
        final TextureBuild build;
        RingSurfaceGpu.Upload upload;
        TextureUpload surface, wall;

        StagedTextureBuild(TextureBuild build) {
            this.build = build;
            if (build.mesh() != null) upload = RingSurfaceGpu.beginUpload(build.mesh(), vertexBuffer);
        }

        TextureBuild build() { return build; }

        boolean advance() {
            if (upload != null && !upload.complete()) {
                upload.advance();
                return false;
            }
            var images = build.images();
            if (surface == null) {
                boolean unchanged = surfaceTexture != null && surfaceCompletion == 1F
                        && build.snapshot().atlas().isComplete()
                        && RingSurfaceRowUpdates.unchanged(surfaceHashes, images.hashes());
                if (!unchanged) {
                    RingSurfaceRowUpdates.Level[] resident = null;
                    AtlasTexture target = null;
                    if (spareTexture != null && spareWidth == images.columns()
                            && RingSurfaceRowUpdates.compatible(spareHashes, images.hashes())) {
                        target = spareTexture;
                        resident = spareHashes;
                        spareTexture = null;
                        spareHashes = null;
                    }
                    surface = new TextureUpload(images.levels(), images.hashes(), target, resident);
                }
            }
            if (surface != null && !surface.cursor.done()) {
                surface.advance();
                return false;
            }
            if (build.wallImages() != null && wall == null) {
                var levels = build.wallImages();
                wall = new TextureUpload(levels, null, null, null);
            }
            if (wall != null && !wall.cursor.done()) {
                wall.advance();
                return false;
            }
            return true;
        }

        @Override public void close() {
            try {
                if (surface != null) surface.close();
                if (wall != null) wall.close();
                if (upload != null) upload.close();
            } finally {
                // All GPU resources above stay on this thread. Release only the CPU buffers.
                BUILD_WORKER.release(build::close);
            }
        }
    }

    /** GPU-only target. All CPU pixels already belong to the staged mip images. */
    private static final class AtlasTexture extends AbstractTexture {
        @Override public void load(net.minecraft.server.packs.resources.ResourceManager manager) { }
        @Override public void close() { releaseId(); }
    }

    /** Writes only into a texture that belongs exclusively to this pending build. */
    private static final class TextureUpload implements AutoCloseable {
        final NativeImage[] levels;
        final RingSurfaceRowUpdates.Cursor cursor;
        final int budget;
        AtlasTexture target;

        TextureUpload(NativeImage[] levels, RingSurfaceRowUpdates.Level[] hashes, AtlasTexture reuse, RingSurfaceRowUpdates.Level[] resident) {
            this.levels = levels;
            int width = levels[0].getWidth(), height = levels[0].getHeight();
            budget = hashes == null ? RingSurfaceRowUpdates.WALL_UPLOAD_BUDGET : RingSurfaceRowUpdates.UPLOAD_BUDGET;
            cursor = hashes == null ? new RingSurfaceRowUpdates.Cursor(width, height, levels.length)
                    : new RingSurfaceRowUpdates.Cursor(resident, hashes);
            target = reuse != null ? reuse : new AtlasTexture();
            try {
                target.bind();
                if (reuse == null) TextureUtil.prepareImage(target.getId(), levels.length - 1, width, height);
            } catch (RuntimeException | Error ex) { close(); throw ex; }
        }

        void advance() {
            target.bind();
            cursor.transferPatches(budget, (mip, x, y, width, height) ->
                    levels[mip].upload(mip, x, y, x, y, width, height, true, false, true, false));
            target.setFilter(true, true);
            RenderSystem.texParameter(3553, 33085, levels.length - 1);
            RenderSystem.texParameter(3553, 10242, 10497);
            RenderSystem.texParameter(3553, 10243, 33071);
        }

        AtlasTexture take() {
            AtlasTexture result = target;
            target = null;
            return result;
        }

        @Override public void close() {
            if (target != null) target.close();
            target = null;
        }
    }

    private record MeshInputs(double referenceY, int wallTopY, int wallHeightBlocks, int wallThickness,
                              RingWallShaderStyle.Encoded wallStyle, boolean sameAtlas,
                              boolean hasMesh, boolean detailed, long fingerprint, RingSurfaceMeshBytes meshIdentity,
                              dev.ringworld.world.RingWallStyle savedStyle, long seed, int bottomY, int[] palette, RingWallTexture.ContentKey previousWallKey,
                              RingSurfaceGpu.Plan displayed) { }

    private static void flagRenderStall(String operation, long started) {
        long elapsed = System.nanoTime() - started;
        if (Boolean.getBoolean("ringworld.profileSurfaceBuilds") && elapsed >= 1_000_000L) {
            RingWorldMod.LOGGER.info("RingWorld surface timing: {} took {} ms", operation, elapsed / 1_000_000.0);
        }
        if (elapsed >= 16_000_000L) {
            RingWorldMod.LOGGER.warn("RingWorld render stall candidate: {} took {} ms", operation,
                    String.format(java.util.Locale.ROOT, "%.2f", elapsed / 1_000_000.0));
        }
    }

    private static float presentHeightOr(float[] heights, int index, float fallback) {
        return Float.isFinite(heights[index]) ? heights[index] : fallback;
    }

    private static int lightAlpha(double blockLight) {
        return Math.max(0, Math.min(255, (int)Math.round(blockLight * 255.0 / 15.0)));
    }

    private static int mipLevels(int width, int height) {
        int levels = 1;
        // Minecraft's GpuTexture reports raw shifted dimensions rather than
        // clamping each axis to one. Stop before either non-square axis would
        // become zero.
        int smallest = Math.min(width, height);
        while (smallest > 1) {
            smallest >>= 1;
            levels++;
        }
        return levels;
    }

    /** A complete published scene, including the preceding side of its cross-fade.
     * Newer complete revisions may still be building; they do not invalidate
     * the coherent complete scene already displayed. Client-thread only. */
    public static boolean captureReady() {
        var atlas = DhAtlasSupport.displayedSource();
        return VOXELS.ready() && atlas != null && atlas.isComplete() && shader != null
                && vertexBuffer != null && vertexCount > 0 && surfaceTexture != null && bufferedMeshDetailed
                && bufferedWorldHash == atlas.worldHash()
                && bufferedGeometry != null && bufferedGeometry.equals(ClientRingState.geometry())
                && surfaceCompletion >= 1.0F
                && (previousSurfaceTexture == null || previousSurfaceCompletion >= 1.0F);
    }

    public static boolean displayReady() {
        return vertexBuffer != null && surfaceTexture != null && pendingTextureBuild == null && stagedTextureBuild == null
                && bufferedAtlasRevision == DhAtlasSupport.revision();
    }

    public static void clear() {
        VOXELS.clear();
        DhAtlasSupport.clear();
        textureBuildGeneration++;
        StagedTextureBuild staged = stagedTextureBuild;
        stagedTextureBuild = null;
        if (staged != null) staged.close();
        CompletableFuture<TextureBuild> abandonedBuild = pendingTextureBuild;
        if (abandonedBuild != null) BUILD_WORKER.abandon(abandonedBuild, TextureBuild::close);
        pendingTextureBuild = null;
        if (staging != null) BUILD_WORKER.release(staging::close);
        staging = null;
        if (vertexBuffer != null) vertexBuffer.close();
        vertexBuffer = null;
        vertexCount = 0;
        destroySurfaceTexture();
        bufferedGeometry = null;
        bufferedWorldHash = 0L;
        bufferedAtlasRevision = -1;
        bufferedMeshDetailed = false;
        bufferedPreview = null;
        bufferedMeshIdentity = null;
        bufferedMeshHeightFingerprint =
                RingSurfaceBuildSnapshot.NO_DETAILED_HEIGHT_FINGERPRINT;
        projectionDiagnosticWorldHash = Long.MIN_VALUE;
        legacyProxyRevealScale = 1.0F;
        legacyProxyVisibleCompletion = 1.0F;
        legacyProxyGenerationFog = 0.0F;
        legacyProxyDrawnThisFrame = false;
        legacyStreamingFadeStartBlocks = 0.0F;
        legacyStreamingOpaqueFromBlocks = 0.0F;
        legacyStreamingWindowComplete = false;
        invalidateStreamingCoverageProof();
    }

    /** 1.21.1-only bridge; shared profile and wire fields remain unchanged. */
    public static float legacyProxyRevealScale() {
        return legacyProxyRevealScale;
    }

    public static float legacyProxyVisibleCompletion() {
        return legacyProxyVisibleCompletion;
    }

    public static float legacyProxyGenerationFog() {
        return legacyProxyGenerationFog;
    }

    /** The water pass samples only a fully built surface drawn for this view. */
    public static int waterSurfaceTexture() {
        return legacyProxyDrawnThisFrame && bufferedMeshDetailed && surfaceCompletion == 1.0F && surfaceTexture != null
                ? surfaceTexture.getId() : 0;
    }

    public static float legacyProxyDrawnThisFrame() {
        return legacyProxyDrawnThisFrame ? 1.0F : 0.0F;
    }

    public static float legacyStreamingFadeStartBlocks() {
        return legacyStreamingFadeStartBlocks;
    }

    public static float legacyStreamingOpaqueFromBlocks() {
        return legacyStreamingOpaqueFromBlocks;
    }

    public static boolean legacyStreamingWindowComplete() {
        return legacyStreamingWindowComplete;
    }

    /** Testable raw teardown state, independent of whether a client level is open. */
    public static boolean sessionCleared() {
        return vertexBuffer == null && vertexCount == 0
                && bufferedMeshIdentity == null
                && surfaceTexture == null && previousSurfaceTexture == null
                && wallTexture == null && bufferedWallKey == null
                && bufferedGeometry == null && bufferedWorldHash == 0L
                && spareTexture == null && pendingTextureBuild == null && stagedTextureBuild == null && staging == null && legacyProxyRevealScale == 1.0F
                && legacyProxyVisibleCompletion == 1.0F
                && legacyProxyGenerationFog == 0.0F
                && !legacyProxyDrawnThisFrame
                && legacyStreamingFadeStartBlocks == 0.0F
                && legacyStreamingOpaqueFromBlocks == 0.0F
                && !legacyStreamingWindowComplete
                && streamingCoverageLevel == null
                && streamingCoverageCameraChunkX == Integer.MIN_VALUE
                && streamingCoverageCameraChunkZ == Integer.MIN_VALUE
                && streamingCoverageEffectiveChunks == -1
                && streamingCoverageLoadedChunkCount == -1
                && streamingCoverageChunkIdentities.length == 0
                && streamingCoverageObservedChunkIdentities.length == 0
                && streamingCoverageEvaluatedGameTime == Long.MIN_VALUE
                && streamingCoverageReadyObservations == 0
                && !streamingCoverageTransferPending
                && !streamingCoverageComplete;
    }

    private static void destroySurfaceTexture() {
        if (wallTexture != null) wallTexture.close();
        wallTexture = null;
        bufferedWallKey = null;
        if (previousSurfaceTexture != null) previousSurfaceTexture.close();
        previousSurfaceTexture = null;
        if (spareTexture != null) spareTexture.close();
        spareTexture = null;
        surfaceHashes = previousHashes = spareHashes = null;
        if (surfaceTexture != null) surfaceTexture.close();
        surfaceTexture = null;
        surfaceCompletion = 0.0F;
        previousSurfaceCompletion = 0.0F;
        surfaceFog = previousSurfaceFog = 0.0F;
        textureMorphStartedNanos = 0L;
    }

    private static void retirePreviousSurface() {
        if (previousSurfaceTexture == null) return;
        if (spareTexture != null) spareTexture.close();
        spareTexture = previousSurfaceTexture;
        spareHashes = previousHashes;
        spareWidth = previousWidth;
        previousHashes = null;
        previousSurfaceTexture = null;
    }
}
