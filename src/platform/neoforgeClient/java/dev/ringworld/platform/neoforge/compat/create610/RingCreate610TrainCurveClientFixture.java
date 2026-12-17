package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.trains.track.TrackPlacement;
import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.api.visual.BlockEntityVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.impl.visualization.VisualManagerImpl;
import dev.engine_room.flywheel.impl.visualization.storage.BlockEntityStorage;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.compat.Screenshot;
import dev.ringworld.client.mixin.CreateWorldScreenInvoker;
import dev.ringworld.world.RingGeometry;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;

/** First unmodified-adapter C3 TrackVisual and real two-click curve probe. */
public final class RingCreate610TrainCurveClientFixture {
    public static final String ENABLE_PROPERTY = "ringworld.createCompatTrainCurveClient";
    public static final String EXPECTED_BACKEND_PROPERTY =
            "ringworld.createCompatTrainCurveBackend";
    public static final String ROUTE_PROPERTY = "ringworld.createCompatTrainCurveRoute";
    public static final String EMBEDDING_LIFECYCLE_PROPERTY =
            "ringworld.createCompatTrainCurveEmbeddingLifecycle";
    public static final String DENSITY_PROPERTY =
            "ringworld.createCompatTrainCurveDensity";
    private static final String WORLD_NAME = "RingWorld Create Train Curve C3";
    private static final int TIMEOUT_TICKS = 1_800;
    private static final RingCreate610TrainCurveClientFixture INSTANCE =
            new RingCreate610TrainCurveClientFixture();

    private boolean worldScreenOpened;
    private boolean worldStarted;
    private boolean serverPending;
    private volatile String failure;
    private volatile List<BlockPos> canonicalEndpoints;
    private volatile Boolean serverFirstCanonical;
    private volatile Boolean serverSelectionCleared;
    private volatile RingCreate610TrainGraphFixture.CurveProbeSnapshot serverSnapshot;
    private volatile int serverGraphCount = -1;
    private volatile int loggedServerGraphCount = Integer.MIN_VALUE;
    private volatile boolean loggedServerSnapshot;
    private volatile boolean loggedUnclearedSelection;
    private int stage;
    private int stageTicks;
    private int ticks;
    private boolean firstClicked;
    private boolean secondClicked;
    private boolean screenshotRequested;
    private int auditCaptureIndex;
    private int auditPoseTicks;
    private int auditPositionedIndex = -1;
    private int chartHop;
    private boolean secondApproachRequested;
    private boolean embeddingSuppressionInitialized;
    private boolean lateGeometryReleased;
    private boolean lateGeometryCurvedLogged;
    private int lateGeometryVisualIdentity;
    private int lateGeometryKineticVisualIdentity;
    private int lateGeometryKineticEmbeddingIdentity;
    private boolean cleanupRequested;
    private volatile boolean cleanupComplete;
    private boolean readdPrepared;
    private boolean readdGeneration;
    private boolean originRecreationRequested;
    private int originVisualIdentity;
    private int preReaddVisualIdentity;
    private boolean diagnosticsReset;
    private boolean densityRequested;
    private volatile int densityPrepared;
    private int densityReadyTick = -1;
    private int densityPeakInstances;
    private BlockPos densityTimingOwner;

    private RingCreate610TrainCurveClientFixture() { }

    public static RingCreate610TrainCurveClientFixture instance() { return INSTANCE; }

    public boolean startWorldIfEnabled(Minecraft client) {
        if (!Boolean.getBoolean(ENABLE_PROPERTY) || client.level != null || worldStarted)
            return false;
        if (!diagnosticsReset) {
            diagnosticsReset = true;
            RingCreate610TrackRenderDiagnostics.reset();
        }
        if (Boolean.getBoolean(EMBEDDING_LIFECYCLE_PROPERTY)
                && !embeddingSuppressionInitialized) {
            embeddingSuppressionInitialized = true;
            RingCreate610ClientDiagnostics.suppressKineticEmbeddingGeometryForFixture(true);
        }
        if (!worldScreenOpened) {
            if (!(client.screen instanceof TitleScreen)) return true;
            CreateWorldScreen.openFresh(client, client.screen);
            worldScreenOpened = true;
            return true;
        }
        if (client.screen instanceof CreateWorldScreen screen) {
            WorldCreationUiState creator = screen.getUiState();
            creator.setName(WORLD_NAME);
            creator.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            creator.setAllowCommands(true);
            creator.setSeed("-2162056627494116761");
            ((CreateWorldScreenInvoker) screen).ringworld$createLevel();
            worldStarted = true;
        }
        return true;
    }

    public boolean tick(Minecraft client) {
        if (!Boolean.getBoolean(ENABLE_PROPERTY)) return false;
        if (startWorldIfEnabled(client)) return true;
        if (Boolean.getBoolean(EMBEDDING_LIFECYCLE_PROPERTY)
                && !lateGeometryReleased) {
            RingCreate610ClientDiagnostics.suppressKineticEmbeddingGeometryForFixture(true);
        }
        client.options.pauseOnLostFocus = false;
        if (client.screen instanceof PauseScreen) client.setScreen(null);
        if (++ticks > TIMEOUT_TICKS) return finish(client, false, "timeout stage=" + stage);
        if (failure != null) return finish(client, false, failure);
        if (client.level == null || client.player == null || client.getSingleplayerServer() == null
                || ClientRingState.geometry() == null) return true;
        try {
            switch (stage) {
                case 0 -> prepare(client);
                case 1 -> selectFirst(client);
                case 2 -> connectSecond(client);
                case 3 -> verifyAndCapture(client);
                case 4 -> verifyRenderOriginRecreation(client);
                case 5 -> removeAndReadd(client);
                case 7 -> finalCleanupAndFinish(client);
                default -> { return finish(client, false, "invalid stage=" + stage); }
            }
        } catch (Throwable caught) {
            if (RingCreate610TrackRenderDiagnostics.enabled()) {
                RingWorldMod.LOGGER.error("[create-train-curve-c3] render audit failure", caught);
            }
            return finish(client, false, "client fixture failure: " + caught);
        }
        stageTicks++;
        return true;
    }

    private void prepare(Minecraft client) {
        if (stageTicks < 30 || serverPending) return;
        runServer(client, "prepare", level ->
                canonicalEndpoints = RingCreate610TrainGraphFixture.prepareCurveClientProbe(
                        level, route()));
        advance(1);
    }

    private void selectFirst(Minecraft client) {
        if (serverPending || canonicalEndpoints == null || stageTicks < 40) return;
        RingGeometry geometry = ClientRingState.geometry();
        if (!driveToChart(client, geometry)) return;
        BlockPos firstCanonical = canonicalEndpoints.getFirst();
        BlockPos first = image(firstCanonical, client.player.getX(), geometry);
        BlockPos secondImage = image(canonicalEndpoints.get(1), first.getX(), geometry);
        if (stageTicks % 100 == 0) {
            RingWorldMod.LOGGER.info(
                    "[create-train-curve-c3] stage1 route={} player={}/{}/{} first={} "
                            + "item={} firstBlock={} secondBlock={}",
                    route(), client.player.getX(), client.player.getY(), client.player.getZ(),
                    first, BuiltInRegistries.ITEM.getKey(
                            client.player.getMainHandItem().getItem()),
                    BuiltInRegistries.BLOCK.getKey(client.level.getBlockState(first).getBlock()),
                    BuiltInRegistries.BLOCK.getKey(
                            client.level.getBlockState(secondImage).getBlock()));
            RingWorldMod.LOGGER.info(
                    "[create-train-curve-c3] stage1-state firstClicked={} serverFirst={} clientSelected={}",
                    firstClicked, serverFirstCanonical,
                    client.player.getMainHandItem().get(
                            AllDataComponents.TRACK_CONNECTING_FROM));
        }
        if (!BuiltInRegistries.ITEM.getKey(client.player.getMainHandItem().getItem())
                .toString().equals("create:track")) return;
        if (!BuiltInRegistries.BLOCK.getKey(client.level.getBlockState(first).getBlock())
                        .toString().equals("create:track")
                || !BuiltInRegistries.BLOCK.getKey(client.level.getBlockState(secondImage).getBlock())
                        .toString().equals("create:track")) return;
        configureCamera(client);
        if (firstClicked && !Boolean.TRUE.equals(serverFirstCanonical)
                && client.player.getMainHandItem().get(
                        AllDataComponents.TRACK_CONNECTING_FROM) == null
                && stageTicks >= 60 && stageTicks % 20 == 0) {
            // A normal-chart control reaches its freshly streamed chunk much
            // sooner than the seam-hop routes. Retry only while neither side
            // owns a selection component; no persisted or presentation state
            // is mutated by this fixture retry.
            firstClicked = false;
        }
        if (!firstClicked) {
            firstClicked = true;
            InteractionResult result = click(client, first);
            if (!result.consumesAction()) throw new IllegalStateException("first click did not select track");
            return;
        }
        if (!Boolean.TRUE.equals(serverFirstCanonical) && !serverPending && stageTicks % 5 == 0) {
            runServer(client, "validate first component", level -> {
                ServerPlayer player = level.getServer().getPlayerList()
                        .getPlayer(client.player.getUUID());
                TrackPlacement.ConnectingFrom serverSelected = player == null ? null
                        : player.getMainHandItem().get(AllDataComponents.TRACK_CONNECTING_FROM);
                serverFirstCanonical = serverSelected != null
                        && serverSelected.pos().equals(firstCanonical);
            });
            return;
        }
        if (!Boolean.TRUE.equals(serverFirstCanonical)) return;
        TrackPlacement.ConnectingFrom selected =
                client.player.getMainHandItem().get(AllDataComponents.TRACK_CONNECTING_FROM);
        if (selected == null) return;
        if (!selected.pos().equals(firstCanonical))
            throw new IllegalStateException(
                    "client selection owner mismatch expected=" + firstCanonical
                            + " observed=" + selected);
        RingWorldMod.LOGGER.info(
                "[create-train-curve-c3] first-click clientPresentation={} serverCanonical={} secondPresentation={}",
                first, firstCanonical, secondImage);
        advance(2);
    }

    private void connectSecond(Minecraft client) {
        if (serverPending || stageTicks < 10) return;
        RingGeometry geometry = ClientRingState.geometry();
        BlockPos first = image(canonicalEndpoints.getFirst(), client.player.getX(), geometry);
        BlockPos second = image(canonicalEndpoints.get(1), first.getX(), geometry);
        double approachX = route().equals("low") ? 1.5
                : route().equals("normal") ? 512.5
                : geometry.circumferenceBlocks() + 2.5;
        if (Math.abs(client.player.getX() - approachX) > 5.0
                || Math.abs(client.player.getZ() - 90.5) > 5.0) {
            if (!secondApproachRequested) {
                secondApproachRequested = true;
                teleportPlayer(client, geometry.wrapBlockX((int) Math.floor(approachX)) + .5,
                        90.5);
            }
            return;
        }
        if (!secondClicked) {
            secondClicked = true;
            InteractionResult result = click(client, second);
            if (!result.consumesAction())
                throw new IllegalStateException("second click did not accept the periodic curve");
            advance(3);
        }
    }

    private void verifyAndCapture(Minecraft client) {
        if ((serverSnapshot == null || !Boolean.TRUE.equals(serverSelectionCleared))
                && !serverPending && stageTicks >= 20 && stageTicks % 5 == 0) {
            boolean diagnose = stageTicks % 100 == 0;
            runServer(client, "validate connected graph", level -> {
                serverGraphCount = com.simibubi.create.Create.RAILWAYS.trackNetworks.size();
                if (serverGraphCount == 1 && serverSnapshot == null)
                    serverSnapshot = RingCreate610TrainGraphFixture.curveClientProbeSnapshot(
                            level, canonicalEndpoints);
                ServerPlayer player = level.getServer().getPlayerList()
                        .getPlayer(client.player.getUUID());
                serverSelectionCleared = player != null && !player.getMainHandItem()
                        .has(AllDataComponents.TRACK_CONNECTING_FROM);
                boolean stateChanged = loggedServerGraphCount != serverGraphCount
                        || (!loggedServerSnapshot && serverSnapshot != null)
                        || (!loggedUnclearedSelection
                                && Boolean.FALSE.equals(serverSelectionCleared));
                if (diagnose || stateChanged) {
                    RingWorldMod.LOGGER.info(
                            "[create-train-curve-c3] stage3-server graphs={} snapshot={} "
                                    + "selectionCleared={} selected={}",
                            serverGraphCount, serverSnapshot != null, serverSelectionCleared,
                            player == null ? null : player.getMainHandItem()
                                    .get(AllDataComponents.TRACK_CONNECTING_FROM));
                    loggedServerGraphCount = serverGraphCount;
                    loggedServerSnapshot |= serverSnapshot != null;
                    loggedUnclearedSelection |= Boolean.FALSE.equals(serverSelectionCleared);
                }
            });
            return;
        }
        if (serverPending || serverSnapshot == null || !Boolean.TRUE.equals(serverSelectionCleared)
                || stageTicks < 80) {
            if (stageTicks >= 80 && stageTicks % 100 == 0)
                logStageThree("server-prerequisite", client, null);
            return;
        }
        int density = densityCount();
        if (density > 1 && densityPrepared != density) {
            if (!densityRequested && !serverPending) {
                densityRequested = true;
                runServer(client, "add native curve density", level ->
                        densityPrepared = RingCreate610TrainGraphFixture.addCurveClientDensity(
                                level, canonicalEndpoints, density));
            }
            return;
        }
        if (density > 1 && densityReadyTick < 0) {
            densityReadyTick = stageTicks;
            return;
        }
        RingGeometry geometry = ClientRingState.geometry();
        boolean renderAudit = RingCreate610TrackRenderDiagnostics.enabled();
        BlockPos firstCanonical = canonicalEndpoints.getFirst();
        BlockPos first = image(firstCanonical, client.player.getX(), geometry);
        BlockPos second = image(canonicalEndpoints.get(1), first.getX(), geometry);
        String expectedBackend = System.getProperty(
                EXPECTED_BACKEND_PROPERTY, "flywheel:indirect");
        if (!backend().equals(expectedBackend))
            throw new IllegalStateException("TrackVisual gate expected " + expectedBackend
                    + ", observed " + backend());
        VisualizationManager manager = VisualizationManager.get(client.level);
        ClientOwner clientOwner = null;
        BlockEntityVisual<?> visual = null;
        BlockPos visualPosition = null;
        net.minecraft.core.Vec3i renderOrigin = null;
        RingCreate610TrackVisualPoseTable.Snapshot trackPoseSnapshot = null;
        if (!expectedBackend.equals("flywheel:off")) {
            if (manager == null
                    || !(manager.blockEntities() instanceof VisualManagerImpl<?, ?> visualManager)
                    || !(visualManager.getStorage() instanceof BlockEntityStorage storage)) {
                if (stageTicks % 100 == 0)
                    logStageThree("visualization-manager-unavailable", client, null);
                return;
            }
            clientOwner = findClientCurveOwner(client, storage, first, geometry);
            if (clientOwner == null) {
                if (stageTicks % 100 == 0)
                    logStageThree("client-owner-unavailable", client, storage);
                return;
            }
            visual = clientOwner.visual();
            densityTimingOwner = clientOwner.owner();
            if (!visual.getClass().getName().equals(
                    "com.simibubi.create.content.trains.track.TrackVisual")) {
                if (stageTicks % 100 == 0)
                    RingWorldMod.LOGGER.info(
                            "[create-train-curve-c3] stage3-wait reason=wrong-visual-class class={}",
                            visual.getClass().getName());
                return;
            }
            visualPosition = trackVisualPosition(visual);
            renderOrigin = manager.renderOrigin();
            RingCreate610KineticEmbeddingOwner.Snapshot forbiddenTrackEmbedding =
                    ((RingCreate610KineticEmbeddingAccess) (Object) storage)
                            .ringworld$kineticEmbeddingSnapshot(clientOwner.blockEntity());
            if (forbiddenTrackEmbedding.visualIdentity() != -1
                    || forbiddenTrackEmbedding.embeddingIdentity() != -1) {
                throw new IllegalStateException(
                        "TrackVisual incorrectly retained a block-owner child embedding "
                                + forbiddenTrackEmbedding);
            }
            trackPoseSnapshot = ((RingCreate610TrackVisualAccess) visual)
                    .ringworld$trackVisualPoseSnapshot();
            RingCreate610TrackRenderDiagnostics.TrackVisualLifecycle trackLifecycle =
                    RingCreate610TrackRenderDiagnostics.trackVisualLifecycle();
            densityPeakInstances = Math.max(
                    densityPeakInstances, trackLifecycle.peakInstances());
            if (density > 1 && trackLifecycle.active() < density) {
                if (stageTicks - densityReadyTick < 360) return;
                throw new IllegalStateException(
                        "curve density visuals did not become active " + trackLifecycle);
            }
            RingCreate610KineticEmbeddingOwner.Snapshot kineticSnapshot =
                    coexistingKineticSnapshot(client, storage, geometry);
            if (Boolean.getBoolean(EMBEDDING_LIFECYCLE_PROPERTY)
                    && kineticSnapshot == null) {
                if (stageTicks < 240) return;
                throw new IllegalStateException(
                        "coexisting exact KineticBlockEntity visual was not created");
            }
            if (trackPoseSnapshot.instances() <= 0
                    || trackPoseSnapshot.captures() <= 0
                    || trackPoseSnapshot.nativePose() == null
                    || trackPoseSnapshot.appliedPose() == null) {
                throw new IllegalStateException(
                        "TrackVisual per-instance identity table is incomplete " + trackPoseSnapshot);
            }
            if (readdGeneration) {
                if (System.identityHashCode(visual) == preReaddVisualIdentity
                        || trackPoseSnapshot.transformed() <= 0
                        || Boolean.getBoolean(EMBEDDING_LIFECYCLE_PROPERTY)
                                && (kineticSnapshot == null || !kineticSnapshot.curved())) {
                    throw new IllegalStateException(
                            "re-added TrackVisual generation is invalid " + trackPoseSnapshot);
                }
                RingWorldMod.LOGGER.info(
                        "[create-train-trackvisual-fix] readd PASS oldVisual={} newVisual={} "
                                + "instances={} captures={} frames={} transformed={} "
                                + "ownedTrackEmbeddings=0 realTwoClick=true",
                        preReaddVisualIdentity, System.identityHashCode(visual),
                        trackPoseSnapshot.instances(), trackPoseSnapshot.captures(),
                        trackPoseSnapshot.frames(), trackPoseSnapshot.transformed());
                advance(7);
                return;
            }
            if (Boolean.getBoolean(EMBEDDING_LIFECYCLE_PROPERTY)) {
                if (!lateGeometryReleased) {
                    if (!sameMatrix(trackPoseSnapshot.nativePose(),
                            trackPoseSnapshot.appliedPose(), 1.0e-5F))
                        throw new IllegalStateException(
                                "late-geometry TrackVisual did not retain native poses "
                                        + trackPoseSnapshot);
                    lateGeometryVisualIdentity = System.identityHashCode(visual);
                    if (kineticSnapshot == null || kineticSnapshot.curved()
                            || kineticSnapshot.identityUpdates() == 0) {
                        throw new IllegalStateException(
                                "coexisting kinetic owner did not remain identity "
                                        + kineticSnapshot);
                    }
                    lateGeometryKineticVisualIdentity = kineticSnapshot.visualIdentity();
                    lateGeometryKineticEmbeddingIdentity = kineticSnapshot.embeddingIdentity();
                    RingCreate610ClientDiagnostics
                            .suppressKineticEmbeddingGeometryForFixture(false);
                    lateGeometryReleased = true;
                    RingWorldMod.LOGGER.info(
                            "[create-train-trackvisual-fix] late-geometry identity visual={} "
                                    + "instances={} kineticVisual={} kineticEmbedding={} "
                                    + "ownedTrackEmbeddings=0 captures={} frames={}",
                            lateGeometryVisualIdentity, trackPoseSnapshot.instances(),
                            lateGeometryKineticVisualIdentity,
                            lateGeometryKineticEmbeddingIdentity,
                            trackPoseSnapshot.captures(), trackPoseSnapshot.frames());
                    return;
                }
                if (sameMatrix(trackPoseSnapshot.nativePose(),
                        trackPoseSnapshot.appliedPose(), 1.0e-4F)) {
                    if (stageTicks < 200) return;
                    throw new IllegalStateException(
                            "late-geometry TrackVisual did not transition to curved");
                }
                if (System.identityHashCode(visual) != lateGeometryVisualIdentity) {
                    throw new IllegalStateException(
                            "late-geometry TrackVisual changed identity " + trackPoseSnapshot);
                }
                if (kineticSnapshot == null || !kineticSnapshot.curved()
                        || kineticSnapshot.visualIdentity()
                                != lateGeometryKineticVisualIdentity
                        || kineticSnapshot.embeddingIdentity()
                                != lateGeometryKineticEmbeddingIdentity) {
                    throw new IllegalStateException(
                            "coexisting kinetic owner changed or remained flat "
                                    + kineticSnapshot);
                }
                if (!lateGeometryCurvedLogged) {
                    lateGeometryCurvedLogged = true;
                    RingWorldMod.LOGGER.info(
                            "[create-train-trackvisual-fix] late-geometry curved PASS visual={} "
                                    + "instances={} transformed={} finite={} nativeRestored=true",
                            System.identityHashCode(visual), trackPoseSnapshot.instances(),
                            trackPoseSnapshot.transformed(), finite(trackPoseSnapshot.appliedPose()));
                }
            }
            if (trackPoseSnapshot.transformed() <= 0
                    || !finite(trackPoseSnapshot.appliedPose())) {
                throw new IllegalStateException(
                        "TrackVisual per-instance poses are not finite and curved "
                                + trackPoseSnapshot);
            }
            if (trackPoseSnapshot.lastFrameMalformed() != 0
                    || trackPoseSnapshot.lastFrameTransformed()
                            != trackPoseSnapshot.instances()) {
                throw new IllegalStateException(
                        "TrackVisual frame was only partially curved; transformed must equal "
                                + "captured instances " + trackPoseSnapshot);
            }
        } else if (manager != null) {
            throw new IllegalStateException("Flywheel OFF unexpectedly created a visualization manager");
        }
        if (readdGeneration) {
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-fix] readd PASS backend=flywheel:off "
                            + "owners=0 realTwoClick=true");
            advance(7);
            return;
        }

        double midpointX = (first.getX() + second.getX()) * 0.5;
        double midpointZ = (first.getZ() + second.getZ()) * 0.5;
        if (renderAudit && auditPositionedIndex != auditCaptureIndex) {
            auditPositionedIndex = auditCaptureIndex;
            double cameraX = auditCaptureIndex == 1 ? midpointX - 10.0 : midpointX;
            double cameraY = auditCaptureIndex == 3 ? 145.0 : 132.0;
            double cameraZ = Math.min(first.getZ(), second.getZ())
                    - (auditCaptureIndex == 3 ? 48.0 : auditCaptureIndex == 1 ? 18.0 : 20.0);
            teleportPlayer(client, cameraX, cameraY, cameraZ);
            auditPoseTicks = 0;
            return;
        }
        List<Vec3> target = List.of(
                new Vec3(first.getX() - 1, first.getY() - .25, first.getZ() - 1),
                new Vec3(second.getX() + 1, second.getY() + 1.25, second.getZ() + 1),
                new Vec3(midpointX, first.getY() + .5, midpointZ));
        RingCreate610FixtureProjection.Aim aim = RingCreate610FixtureProjection.aim(
                geometry, client.gameRenderer.getMainCamera().getPosition(), target,
                renderAudit ? switch (auditCaptureIndex) {
                    case 2 -> 28.0;
                    default -> 0.0;
                } : 0.0,
                client.getMainRenderTarget().width, client.getMainRenderTarget().height, 70.0);
        orient(client, aim.yaw(), aim.pitch());
        if (!aim.projection().intersectsViewport(
                client.getMainRenderTarget().width, client.getMainRenderTarget().height)
                || (auditCaptureIndex != 2 || !renderAudit)
                        && !aim.projection().centerInViewport())
            throw new IllegalStateException("curve projection is offscreen " + aim.projection().logValue());
        if (stageTicks < 120) return;
        if (renderAudit && ++auditPoseTicks < 24) return;
        if (!screenshotRequested || renderAudit) {
            screenshotRequested = true;
            String backendName = expectedBackend.substring(expectedBackend.indexOf(':') + 1);
            String poseName = switch (auditCaptureIndex) {
                case 1 -> "oblique";
                case 2 -> "edge";
                case 3 -> "far";
                default -> "close";
            };
            String name = renderAudit
                    ? "ringworld-create-train-c3-trackvisual-audit-" + route() + "-"
                            + backendName + "-" + poseName
                    : "ringworld-create-train-c3-trackvisual-unmodified-" + route()
                            + "-" + backendName;
            BlockPos primaryOwner = findClientPrimaryOwner(client, first);
            RingCreate610TrackJointDiagnostics.Evidence jointEvidence =
                    RingCreate610TrackJointDiagnostics.observe(
                            client, primaryOwner, geometry,
                            client.gameRenderer.getMainCamera().getPosition(),
                            aim.yaw(), aim.pitch(), client.getMainRenderTarget().width,
                            client.getMainRenderTarget().height);
            if (renderAudit && !jointEvidence.allJointScreensInViewport(
                    client.getMainRenderTarget().width, client.getMainRenderTarget().height)) {
                throw new IllegalStateException(
                        "four-joint audit camera does not contain every current and expected joint "
                                + jointEvidence);
            }
            Object renderEvidence = expectedBackend.equals("flywheel:off")
                    ? RingCreate610TrackRenderDiagnostics.offSnapshot(primaryOwner)
                    : trackVisualEvidence(visual, clientOwner.owner(), trackPoseSnapshot, geometry,
                            client.gameRenderer.getMainCamera().getPosition(),
                            aim.yaw(), aim.pitch(), client.getMainRenderTarget().width,
                            client.getMainRenderTarget().height);
            if (renderAudit && renderEvidence == null) return;
            RingWorldMod.LOGGER.info(
                    "[create-train-curve-c3] capture-proof name={} backend={} graph={} nodes={} "
                            + "directed={} curves={} winding={}/{} canonicalConnections={} lengths={} "
                            + "serverConnectionOwners={} firstCanonical={} secondCanonical={} "
                            + "secondPresentation={} clientOwner={} clientKey={} visualClass={} "
                            + "visualIdentity={} visualPos={} renderOrigin={} clientCurves={} "
                            + "camera={} projection={} expectedVisible=true renderAudit={} pose={} "
                            + "expectedTrackSamples={} jointEvidence={} embedding={} evidence={}",
                    name, backend(), serverSnapshot.graphId(), serverSnapshot.nodes(),
                    serverSnapshot.directedEdges(), serverSnapshot.curvedDirectedEdges(),
                    serverSnapshot.positiveWindings(), serverSnapshot.negativeWindings(),
                    serverSnapshot.canonicalConnections(), serverSnapshot.directedLengths(),
                    serverSnapshot.connectionOwners(), firstCanonical,
                    canonicalEndpoints.get(1), second,
                    clientOwner == null ? "none" : clientOwner.owner(),
                    clientOwner == null ? "none" : clientOwner.key(),
                    visual == null ? "none" : visual.getClass().getName(),
                    visual == null ? 0 : System.identityHashCode(visual), visualPosition,
                    renderOrigin, clientCurveSummary(client, first),
                    client.gameRenderer.getMainCamera().getPosition(), aim.projection().logValue(),
                    renderAudit, poseName,
                    expectedTrackSampleProjections(client, primaryOwner, geometry,
                            client.gameRenderer.getMainCamera().getPosition(),
                            aim.yaw(), aim.pitch(), client.getMainRenderTarget().width,
                            client.getMainRenderTarget().height),
                    jointEvidence, trackPoseSnapshot, renderEvidence);
            if (renderAudit) RingCreate610TrackJointDiagnostics.log(name, jointEvidence);
            Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), 1,
                    message -> RingWorldMod.LOGGER.info(
                            "[create-train-curve-c3] screenshot {} {}", name, message.getString()));
            if (!renderAudit || ++auditCaptureIndex == 4) {
                advance(4);
            } else {
                auditPoseTicks = 0;
            }
        }
    }

    private void removeAndReadd(Minecraft client) {
        if (stageTicks < 30 || serverPending) return;
        if (!cleanupRequested) {
            cleanupRequested = true;
            runServer(client, "cleanup", level -> {
                RingCreate610TrainGraphFixture.removeCurveClientProbe(level, canonicalEndpoints);
                cleanupComplete = true;
            });
            return;
        }
        if (!cleanupComplete) return;
        if (readdPrepared) {
            readdGeneration = true;
            firstClicked = false;
            secondClicked = false;
            secondApproachRequested = false;
            serverFirstCanonical = null;
            serverSelectionCleared = null;
            serverSnapshot = null;
            serverGraphCount = -1;
            loggedServerGraphCount = Integer.MIN_VALUE;
            loggedServerSnapshot = false;
            loggedUnclearedSelection = false;
            densityRequested = false;
            densityPrepared = 0;
            densityReadyTick = -1;
            cleanupRequested = false;
            cleanupComplete = false;
            RingGeometry geometry = ClientRingState.geometry();
            teleportPlayer(client, route().equals("normal") ? 502.5
                    : geometry.circumferenceBlocks() - 7.5, 78.5);
            advance(1);
            return;
        }
        if (RingCreate610TrackRenderDiagnostics.enabled()
                && RingCreate610TrackRenderDiagnostics.activeFrames() != 0) {
            throw new IllegalStateException("TrackRenderer diagnostics retained an active frame");
        }
        String expectedBackend = System.getProperty(EXPECTED_BACKEND_PROPERTY, "flywheel:indirect");
        if (!expectedBackend.equals("flywheel:off")) {
            VisualizationManager manager = VisualizationManager.get(client.level);
            if (manager == null
                    || !(manager.blockEntities() instanceof VisualManagerImpl<?, ?> visualManager)
                    || !(visualManager.getStorage() instanceof BlockEntityStorage storage)) return;
            RingCreate610KineticEmbeddingOwner.Snapshot snapshot =
                    ((RingCreate610KineticEmbeddingAccess) (Object) storage)
                            .ringworld$kineticEmbeddingSnapshot(null);
            if (snapshot.ownedCount() != 0) {
                if (stageTicks < 300) return;
                throw new IllegalStateException(
                        "TrackVisual owners did not release after removal " + snapshot);
            }
            if (snapshot.created() != snapshot.deleted() || snapshot.failedDeletes() != 0) {
                throw new IllegalStateException(
                        "TrackVisual removal was not balanced " + snapshot);
            }
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-fix] remove-before-readd PASS owned=0 created={} "
                            + "deleted={} failedDeletes=0 balanced=true",
                    snapshot.created(), snapshot.deleted());
        } else {
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-fix] remove-before-readd PASS "
                            + "backend=flywheel:off owned=0");
        }
        if (!readdPrepared) {
            runServer(client, "prepare re-added curve", level -> {
                canonicalEndpoints = RingCreate610TrainGraphFixture.prepareCurveClientProbe(
                        level, route());
                readdPrepared = true;
            });
            return;
        }
    }

    private void finalCleanupAndFinish(Minecraft client) {
        if (stageTicks < 30 || serverPending) return;
        if (!cleanupRequested) {
            cleanupRequested = true;
            runServer(client, "final cleanup", level -> {
                RingCreate610TrainGraphFixture.removeCurveClientProbe(level, canonicalEndpoints);
                cleanupComplete = true;
            });
            return;
        }
        if (!cleanupComplete) return;
        RingCreate610TrackRenderDiagnostics.TrackVisualLifecycle trackLifecycle =
                RingCreate610TrackRenderDiagnostics.trackVisualLifecycle();
        if (trackLifecycle.active() != 0) {
            if (stageTicks < 300) return;
            throw new IllegalStateException("TrackVisual lifecycle retained active visuals "
                    + trackLifecycle);
        }
        if (trackLifecycle.created() != trackLifecycle.deleted()) {
            throw new IllegalStateException("TrackVisual lifecycle is imbalanced " + trackLifecycle);
        }
        String expectedBackend = System.getProperty(EXPECTED_BACKEND_PROPERTY, "flywheel:indirect");
        if (!expectedBackend.equals("flywheel:off")) {
            VisualizationManager manager = VisualizationManager.get(client.level);
            if (manager == null
                    || !(manager.blockEntities() instanceof VisualManagerImpl<?, ?> visualManager)
                    || !(visualManager.getStorage() instanceof BlockEntityStorage storage)) return;
            RingCreate610KineticEmbeddingOwner.Snapshot snapshot =
                    ((RingCreate610KineticEmbeddingAccess) (Object) storage)
                            .ringworld$kineticEmbeddingSnapshot(null);
            if (snapshot.ownedCount() != 0) {
                if (stageTicks < 300) return;
                throw new IllegalStateException(
                        "re-added TrackVisual owners did not release " + snapshot);
            }
            if (snapshot.created() != snapshot.deleted() || snapshot.failedDeletes() != 0) {
                throw new IllegalStateException(
                        "final TrackVisual removal was not balanced " + snapshot);
            }
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-fix] final-remove PASS owned=0 created={} "
                            + "deleted={} failedDeletes=0 balanced=true",
                    snapshot.created(), snapshot.deleted());
        } else {
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-fix] final-remove PASS backend=flywheel:off owned=0");
        }
        if (densityCount() > 1) {
            if (densityTimingOwner == null)
                throw new IllegalStateException("density timing owner was never bound");
            RingCreate610TrackRenderDiagnostics.FrameStats frames =
                    RingCreate610TrackRenderDiagnostics.trackVisualFrameStats(densityTimingOwner);
            if (frames.samples() < 120 || densityPeakInstances < densityCount() * 60
                    || trackLifecycle.transformed() <= 0) {
                throw new IllegalStateException("curve density evidence is incomplete lifecycle="
                        + trackLifecycle + " peakInstances=" + densityPeakInstances
                        + " frames=" + frames);
            }
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-density] PASS backend={} route={} curves={} "
                            + "peakInstances={} transformed={} active=0 created={} deleted={} "
                            + "frameSamples={} p50Ms={} p95Ms={} p99Ms={} over50Ms={} "
                            + "allocations=not-observable boundedTimingBuffer=2048",
                    expectedBackend, route(), densityCount(), densityPeakInstances,
                    trackLifecycle.transformed(), trackLifecycle.created(),
                    trackLifecycle.deleted(), frames.samples(), frames.p50Ms(),
                    frames.p95Ms(), frames.p99Ms(), frames.over50Ms());
        }
        finish(client, true, "realTwoClick=true canonicalOwnership=true curve=true trackVisual="
                + (expectedBackend.equals("flywheel:off") ? "absent-off" : "observed"));
    }

    private void verifyRenderOriginRecreation(Minecraft client) {
        String expectedBackend = System.getProperty(
                EXPECTED_BACKEND_PROPERTY, "flywheel:indirect");
        if (expectedBackend.equals("flywheel:off")) {
            RingWorldMod.LOGGER.info(
                    "[create-train-trackvisual-fix] origin-recreation skipped "
                            + "backend=flywheel:off owners=0");
            advance(5);
            return;
        }
        RingGeometry geometry = ClientRingState.geometry();
        VisualizationManager manager = VisualizationManager.get(client.level);
        if (!(manager instanceof dev.engine_room.flywheel.impl.visualization
                        .VisualizationManagerImpl exactManager)
                || !(manager.blockEntities() instanceof VisualManagerImpl<?, ?> visualManager)
                || !(visualManager.getStorage() instanceof BlockEntityStorage storage)
                || exactManager.getEngineImpl() == null) return;
        BlockPos first = image(canonicalEndpoints.getFirst(), client.player.getX(), geometry);
        ClientOwner owner = findClientCurveOwner(client, storage, first, geometry);
        if (owner == null) return;
        RingCreate610TrackVisualPoseTable.Snapshot snapshot =
                ((RingCreate610TrackVisualAccess) owner.visual())
                        .ringworld$trackVisualPoseSnapshot();
        int visualIdentity = System.identityHashCode(owner.visual());
        if (!originRecreationRequested) {
            originRecreationRequested = true;
            originVisualIdentity = visualIdentity;
            Object engine = exactManager.getEngineImpl();
            try {
                java.lang.reflect.Field field = findField(engine.getClass(), "renderOrigin");
                Object value = field.get(engine);
                if (!(value instanceof BlockPos oldOrigin))
                    throw new IllegalStateException("unexpected engine render origin " + value);
                BlockPos forced = oldOrigin.offset(10_000, 0, 0);
                field.set(engine, forced);
                RingWorldMod.LOGGER.info(
                        "[create-train-trackvisual-fix] origin-recreation requested "
                                + "oldOrigin={} forcedOrigin={} visual={} instances={} captures={}",
                        oldOrigin, forced, originVisualIdentity,
                        snapshot.instances(), snapshot.captures());
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(
                        "exact Flywheel render-origin ABI drift", failure);
            }
            return;
        }
        if (visualIdentity == originVisualIdentity) {
            if (stageTicks < 160) return;
            throw new IllegalStateException(
                    "native render-origin recreation did not replace TrackVisual identities");
        }
        // Flywheel replaces the visual during the client tick, before the replacement's
        // first SimpleDynamicVisual frame. Give that first frame a bounded opportunity to
        // apply the RingWorld pose; accepting the replacement immediately would turn the
        // exact tick/render ordering into a fixture race.
        if (snapshot.frames() <= 0 || snapshot.transformed() <= 0) {
            if (stageTicks < 160) return;
            throw new IllegalStateException(
                    "render-origin replacement never received a TrackVisual frame " + snapshot);
        }
        if (!finite(snapshot.appliedPose())) {
            throw new IllegalStateException(
                    "render-origin recreation lost TrackVisual per-instance poses " + snapshot);
        }
        RingWorldMod.LOGGER.info(
                "[create-train-trackvisual-fix] origin-recreation PASS oldVisual={} "
                        + "newVisual={} instances={} captures={} frames={} transformed={} "
                        + "ownedTrackEmbeddings=0",
                originVisualIdentity, visualIdentity, snapshot.instances(), snapshot.captures(),
                snapshot.frames(), snapshot.transformed());
        preReaddVisualIdentity = visualIdentity;
        advance(5);
    }

    private void runServer(Minecraft client, String label,
            java.util.function.Consumer<net.minecraft.server.level.ServerLevel> operation) {
        if (serverPending) return;
        var server = client.getSingleplayerServer();
        if (server == null) return;
        serverPending = true;
        UUID playerId = client.player.getUUID();
        server.execute(() -> {
            try {
                operation.accept(server.overworld());
            } catch (Throwable caught) {
                failure = label + ": " + caught;
                RingWorldMod.LOGGER.error("[create-train-curve-c3] async failure {} player={}",
                        label, playerId, caught);
            } finally {
                serverPending = false;
            }
        });
    }

    private static InteractionResult click(Minecraft client, BlockPos position) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false);
        client.hitResult = hit;
        return client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
    }

    private static BlockPos image(BlockPos canonical, double referenceX, RingGeometry geometry) {
        return dev.ringworld.world.RingBlockCoordinates.nearestImageBlockPos(
                canonical, referenceX, geometry);
    }

    private static ClientOwner findClientCurveOwner(
            Minecraft client, BlockEntityStorage storage, BlockPos first, RingGeometry geometry) {
        for (int dx = -20; dx <= 20; dx++) {
            int x = first.getX() + dx;
            for (int z = 72; z <= 100; z++) {
                BlockPos owner = new BlockPos(x, 120, z);
                if (!(client.level.getBlockEntity(owner)
                        instanceof RingCreate610TrackBlockEntityAccess access)) continue;
                Set<BlockPos> keys = access.ringworld$connectionKeys();
                if (keys.size() != 1) continue;
                BlockPos key = keys.iterator().next();
                if (Math.abs(key.getX() - owner.getX()) >= geometry.circumferenceBlocks() / 2)
                    throw new IllegalStateException(
                            "client curve connection is not in one presentation chart "
                                    + owner + "->" + key);
                BlockEntityVisual<?> visual = storage.visualAtPos(owner.asLong());
                if (visual != null) {
                    BlockEntity blockEntity = client.level.getBlockEntity(owner);
                    if (blockEntity != null)
                        return new ClientOwner(owner, key, blockEntity, visual);
                }
            }
        }
        return null;
    }

    private void logStageThree(
            String reason, Minecraft client, BlockEntityStorage storage) {
        int blockEntities = 0;
        int connected = 0;
        int visuals = 0;
        BlockPos first = canonicalEndpoints.getFirst();
        for (int dx = -20; dx <= 20; dx++) {
            for (int z = 72; z <= 100; z++) {
                BlockPos owner = new BlockPos(first.getX() + dx, 120, z);
                if (!(client.level.getBlockEntity(owner)
                        instanceof RingCreate610TrackBlockEntityAccess access)) continue;
                blockEntities++;
                if (!access.ringworld$connectionKeys().isEmpty()) connected++;
                if (storage != null && storage.visualAtPos(owner.asLong()) != null) visuals++;
            }
        }
        RingWorldMod.LOGGER.info(
                "[create-train-curve-c3] stage3-wait reason={} stageTicks={} serverGraphs={} "
                        + "snapshot={} selectionCleared={} clientTrackBEs={} connectedBEs={} visuals={}",
                reason, stageTicks, serverGraphCount, serverSnapshot != null,
                serverSelectionCleared, blockEntities, connected, visuals);
    }

    private static void configureCamera(Minecraft client) {
        client.options.setCameraType(CameraType.FIRST_PERSON);
        client.options.fov().set(70);
        client.options.hideGui = true;
    }

    private boolean driveToChart(Minecraft client, RingGeometry geometry) {
        if (route().equals("normal")) {
            double target = 502.5;
            if (Math.abs(client.player.getX() - target) < 5.0) return true;
            if (chartHop == 0) {
                chartHop = 1;
                teleportPlayer(client, target, 78.5);
            }
            return false;
        }
        if (route().equals("low")) return driveToLowChart(client, geometry);
        double target = geometry.circumferenceBlocks() - 7.5;
        double x = client.player.getX();
        if (Math.abs(x - target) < 5.0) return true;
        if (chartHop == 0 && x < 100.0) {
            chartHop = 1;
            teleportPlayer(client, 800.5, 78.5);
        } else if (chartHop == 1 && Math.abs(x - 800.5) < 8.0) {
            chartHop = 2;
            teleportPlayer(client, 1_600.5, 78.5);
        } else if (chartHop == 2 && Math.abs(x - 1_600.5) < 8.0) {
            chartHop = 3;
            teleportPlayer(client, target, 78.5);
        }
        return false;
    }

    private boolean driveToLowChart(Minecraft client, RingGeometry geometry) {
        double target = -7.5;
        double x = client.player.getX();
        if (stageTicks % 100 == 0) {
            RingWorldMod.LOGGER.info(
                    "[create-train-curve-c3] low-chart-setup hop={} x={} y={} z={} target={}",
                    chartHop, x, client.player.getY(), client.player.getZ(), target);
        }
        if (Math.abs(x - target) < 1.5) {
            client.options.keyUp.setDown(false);
            return true;
        }
        if (chartHop == 0 && Math.abs(x - 7.5) >= 5.0) {
            chartHop = 1;
            teleportPlayer(client, 7.5, 78.5);
        } else if (chartHop == 1 && Math.abs(x - 7.5) < 8.0) {
            chartHop = 2;
            configureCamera(client);
            orient(client, 90.0F, 0.0F);
            client.options.keyUp.setDown(true);
        } else if (chartHop == 2) {
            orient(client, 90.0F, 0.0F);
            client.options.keyUp.setDown(true);
        }
        return false;
    }

    private static void teleportPlayer(Minecraft client, double x, double z) {
        teleportPlayer(client, x, 122.0, z);
    }

    private static void teleportPlayer(Minecraft client, double x, double y, double z) {
        UUID playerId = client.player.getUUID();
        client.getSingleplayerServer().execute(() -> {
            ServerPlayer player = client.getSingleplayerServer().getPlayerList().getPlayer(playerId);
            if (player != null) {
                player.teleportTo(client.getSingleplayerServer().overworld(), x, y, z,
                        Set.of(), 0.0F, 20.0F);
                if (y > 130.0) {
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                }
            }
        });
    }

    private static void orient(Minecraft client, float yaw, float pitch) {
        client.player.setYRot(yaw);
        client.player.yRotO = yaw;
        client.player.setYHeadRot(yaw);
        client.player.setXRot(pitch);
        client.player.xRotO = pitch;
    }

    private static String backend() {
        return Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString();
    }

    private static String route() {
        String route = System.getProperty(ROUTE_PROPERTY, "high");
        if (!route.equals("normal") && !route.equals("high") && !route.equals("low"))
            throw new IllegalStateException("unknown curve client route " + route);
        return route;
    }

    private static int densityCount() {
        int density = Integer.getInteger(DENSITY_PROPERTY, 1);
        if (density < 1 || density > 16)
            throw new IllegalStateException("curve density must be in [1,16]");
        return density;
    }

    private static BlockPos trackVisualPosition(BlockEntityVisual<?> visual) {
        try {
            java.lang.reflect.Field field = visual.getClass().getDeclaredField("visualPos");
            field.setAccessible(true);
            return (BlockPos) field.get(visual);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact TrackVisual visualPos field is unavailable", failure);
        }
    }

    private static BlockPos findClientPrimaryOwner(Minecraft client, BlockPos first) {
        for (int dx = -20; dx <= 20; dx++) {
            for (int z = 72; z <= 100; z++) {
                BlockPos owner = new BlockPos(first.getX() + dx, 120, z);
                Object track = client.level.getBlockEntity(owner);
                if (track == null || !track.getClass().getName().equals(
                        "com.simibubi.create.content.trains.track.TrackBlockEntity")) continue;
                try {
                    Object raw = track.getClass().getMethod("getConnections").invoke(track);
                    if (!(raw instanceof java.util.Map<?, ?> connections)) continue;
                    for (Object connection : connections.values()) {
                        if ((boolean) connection.getClass().getMethod("isPrimary")
                                .invoke(connection)) return owner;
                    }
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException(
                            "exact primary TrackBlockEntity lookup ABI drift", failure);
                }
            }
        }
        return null;
    }

    private static String trackVisualEvidence(
            BlockEntityVisual<?> visual, BlockPos anchor,
            RingCreate610TrackVisualPoseTable.Snapshot poseSnapshot,
            RingGeometry geometry, Vec3 camera,
            float yaw, float pitch, int width, int height) {
        try {
            java.lang.reflect.Field visualsField = visual.getClass().getDeclaredField("visuals");
            visualsField.setAccessible(true);
            java.util.List<?> curves = (java.util.List<?>) visualsField.get(visual);
            if (curves.isEmpty()) return "no-curve-visuals";
            Object curve = curves.getFirst();
            java.lang.reflect.Field tiesField = curve.getClass().getDeclaredField("ties");
            tiesField.setAccessible(true);
            Object[] ties = (Object[]) tiesField.get(curve);
            if (ties.length == 0) return "no-tie-instances";
            Object blockEntity = Minecraft.getInstance().level.getBlockEntity(anchor);
            java.util.Map<?, ?> connections = (java.util.Map<?, ?>) blockEntity.getClass()
                    .getMethod("getConnections").invoke(blockEntity);
            com.simibubi.create.content.trains.track.BezierConnection connection =
                    connections.values().stream()
                            .filter(com.simibubi.create.content.trains.track.BezierConnection.class::isInstance)
                            .map(com.simibubi.create.content.trains.track.BezierConnection.class::cast)
                            .filter(com.simibubi.create.content.trains.track.BezierConnection::isPrimary)
                            .findFirst().orElseThrow();
            var segments = connection.getBakedSegments();
            BlockPos visualPos = trackVisualPosition(visual);
            int[] indices = {0, ties.length / 2, ties.length - 1};
            java.util.ArrayList<String> samples = new java.util.ArrayList<>();
            for (int index : indices) {
                Object instance = ties[index];
                org.joml.Matrix4f pose = (org.joml.Matrix4f) instance.getClass()
                        .getField("pose").get(instance);
                Object handle = instance.getClass().getMethod("handle").invoke(instance);
                Object state = handle.getClass().getField("state").get(handle);
                Object environment = environmentForState(state);
                int matrixIndex = (int) environment.getClass()
                        .getMethod("matrixIndex").invoke(environment);
                if (matrixIndex != 0) {
                    throw new IllegalStateException(
                            "TrackVisual per-instance curvature must retain root environment index 0, got "
                                    + matrixIndex);
                }
                net.minecraft.core.Vec3i origin = ((VisualizationManager) VisualizationManager
                        .get(Minecraft.getInstance().level)).renderOrigin();
                org.joml.Matrix4f nativePose = new org.joml.Matrix4f()
                        .translate(visualPos.getX(), visualPos.getY(), visualPos.getZ())
                        .mul(segments.tieTransform[index + 1].pose());
                org.joml.Matrix4f expectedPose = new org.joml.Matrix4f();
                if (!RingCreate610TrackInstanceTransform.setCurved(
                        expectedPose, nativePose, origin, camera, geometry)) {
                    throw new IllegalStateException("non-finite expected TrackVisual pose");
                }
                double compositionError = matrixError(pose, expectedPose);
                if (!Double.isFinite(compositionError) || compositionError > 0.003) {
                    throw new IllegalStateException(
                            "TrackVisual per-instance composition differs from RingObjectTransform "
                                    + "error=" + compositionError + " tie=" + index);
                }
                Vec3 intrinsic = new Vec3(
                        origin.getX() + nativePose.m30(), origin.getY() + nativePose.m31(),
                        origin.getZ() + nativePose.m32());
                Vec3 flat = intrinsic.subtract(camera);
                Vec3 curved = geometry.toCameraLocal(intrinsic, camera);
                Vec3 composedRenderLocal = new Vec3(pose.m30(), pose.m31(), pose.m32());
                String flatProjection = RingCreate610FixtureProjection.projectCameraLocal(
                        List.of(flat), flat, yaw, pitch, width, height, 70.0).logValue();
                String curvedProjection = RingCreate610FixtureProjection.projectCameraLocal(
                        List.of(curved), curved, yaw, pitch, width, height, 70.0).logValue();
                Vec3 currentCameraLocal = composedRenderLocal.subtract(
                        camera.x - origin.getX(), camera.y - origin.getY(),
                        camera.z - origin.getZ());
                String currentProjection = RingCreate610FixtureProjection.projectCameraLocal(
                        List.of(currentCameraLocal), currentCameraLocal,
                        yaw, pitch, width, height, 70.0).logValue();
                samples.add("tie=" + index + ":matrixIndex=" + matrixIndex
                        + ":environment=" + environment.getClass().getName()
                        + ":environmentIdentity=" + System.identityHashCode(environment)
                        + ":poseTranslation=" + pose.m30() + "/" + pose.m31() + "/" + pose.m32()
                        + ":intrinsic=" + intrinsic + ":flatProjection=" + flatProjection
                        + ":curvedProjection=" + curvedProjection
                        + ":currentProjection=" + currentProjection
                        + ":composedRenderLocal=" + composedRenderLocal
                        + ":compositionError=" + compositionError);
            }
            java.lang.reflect.Field contextField = findField(
                    visual.getClass().getSuperclass(), "visualizationContext");
            Object context = contextField.get(visual);
            return "context=" + context.getClass().getName()
                    + ":contextIdentity=" + System.identityHashCode(context)
                    + ":instances=" + poseSnapshot.instances()
                    + ":captures=" + poseSnapshot.captures()
                    + ":frames=" + poseSnapshot.frames()
                    + ":transformed=" + poseSnapshot.transformed()
                    + ":samples=" + samples;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact TrackVisual instance diagnostics ABI drift", failure);
        }
    }

    private static double matrixError(org.joml.Matrix4f first, org.joml.Matrix4f second) {
        float[] left = first.get(new float[16]);
        float[] right = second.get(new float[16]);
        double max = 0;
        for (int index = 0; index < left.length; index++) {
            max = Math.max(max, Math.abs(left[index] - right[index]));
        }
        return max;
    }

    private static boolean sameMatrix(
            org.joml.Matrix4f first, org.joml.Matrix4f second, float tolerance) {
        return first != null && second != null && matrixError(first, second) <= tolerance;
    }

    private static boolean finite(org.joml.Matrix4f matrix) {
        if (matrix == null) return false;
        float[] values = matrix.get(new float[16]);
        for (float value : values) if (!Float.isFinite(value)) return false;
        return true;
    }

    private static java.lang.reflect.Field findField(Class<?> type, String name)
            throws NoSuchFieldException {
        Class<?> cursor = type;
        while (cursor != null) {
            try {
                java.lang.reflect.Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                cursor = cursor.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object environmentForState(Object state)
            throws ReflectiveOperationException {
        try {
            return findField(state.getClass(), "environment").get(state);
        } catch (NoSuchFieldException noDirectEnvironment) {
            Object parent = findField(state.getClass(), "parent").get(state);
            return findField(parent.getClass(), "environment").get(parent);
        }
    }

    private static Object trackVisualEnvironment(BlockEntityVisual<?> visual) {
        try {
            java.lang.reflect.Field visualsField = visual.getClass().getDeclaredField("visuals");
            visualsField.setAccessible(true);
            java.util.List<?> curves = (java.util.List<?>) visualsField.get(visual);
            if (curves.isEmpty()) throw new IllegalStateException("TrackVisual has no curve visuals");
            java.lang.reflect.Field tiesField = curves.getFirst().getClass()
                    .getDeclaredField("ties");
            tiesField.setAccessible(true);
            Object[] ties = (Object[]) tiesField.get(curves.getFirst());
            if (ties.length == 0) throw new IllegalStateException("TrackVisual has no tie instances");
            Object handle = ties[0].getClass().getMethod("handle").invoke(ties[0]);
            Object state = handle.getClass().getField("state").get(handle);
            return environmentForState(state);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact TrackVisual environment ABI drift", failure);
        }
    }

    private static String expectedTrackSampleProjections(
            Minecraft client, BlockPos owner, RingGeometry geometry, Vec3 camera,
            float yaw, float pitch, int width, int height) {
        if (owner == null) return "none";
        BlockEntity blockEntity = client.level.getBlockEntity(owner);
        if (blockEntity == null) return "none";
        try {
            Object raw = blockEntity.getClass().getMethod("getConnections").invoke(blockEntity);
            if (!(raw instanceof java.util.Map<?, ?> connections)) return "none";
            Object primary = null;
            for (Object connection : connections.values()) {
                if ((boolean) connection.getClass().getMethod("isPrimary")
                        .invoke(connection)) {
                    primary = connection;
                    break;
                }
            }
            if (primary == null) return "none";
            java.lang.reflect.Method position = primary.getClass()
                    .getMethod("getPosition", double.class);
            dev.ringworld.world.RingObjectTransform root =
                    dev.ringworld.world.RingObjectTransform.fromCameraRelative(
                            geometry, camera, owner.getX() - camera.x,
                            owner.getY() - camera.y, owner.getZ() - camera.z);
            double sine = Math.sin(root.tangentAngleRadians());
            double cosine = Math.cos(root.tangentAngleRadians());
            String[] labels = {"first", "middle", "last"};
            double[] values = {0.0, 0.5, 1.0};
            java.util.ArrayList<String> result = new java.util.ArrayList<>();
            for (int index = 0; index < values.length; index++) {
                Vec3 point = (Vec3) position.invoke(primary, values[index]);
                Vec3 offset = point.subtract(Vec3.atLowerCornerOf(owner));
                Vec3 cameraLocal = root.cameraLocalPosition().add(
                        offset.x * cosine - offset.y * sine,
                        offset.x * sine + offset.y * cosine, offset.z);
                var projection = RingCreate610FixtureProjection.projectCameraLocal(
                        List.of(cameraLocal), cameraLocal,
                        yaw, pitch, width, height, 70.0);
                result.add(labels[index] + "=" + projection.centerX() + "/"
                        + projection.centerY() + "/" + projection.centerDepth());
            }
            return String.join(",", result);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact Bezier sample ABI drift", failure);
        }
    }

    private static RingCreate610KineticEmbeddingOwner.Snapshot coexistingKineticSnapshot(
            Minecraft client, BlockEntityStorage storage, RingGeometry geometry) {
        if (!Boolean.getBoolean(EMBEDDING_LIFECYCLE_PROPERTY)) return null;
        BlockPos first = canonicalEndpointsForMotor();
        BlockPos canonical = new BlockPos(
                geometry.wrapBlockX(first.getX() - 6), first.getY(), 76);
        BlockPos presentation = image(canonical, client.player.getX(), geometry);
        BlockEntity blockEntity = client.level.getBlockEntity(presentation);
        if (!(blockEntity instanceof KineticBlockEntity)) return null;
        BlockEntityVisual<?> visual = storage.visualAtPos(presentation.asLong());
        if (visual == null) return null;
        RingCreate610KineticEmbeddingOwner.Snapshot snapshot =
                ((RingCreate610KineticEmbeddingAccess) (Object) storage)
                        .ringworld$kineticEmbeddingSnapshot(blockEntity);
        if (snapshot.visualIdentity() != System.identityHashCode(visual)
                || snapshot.embeddingIdentity() <= 0 || !snapshot.finitePose()) {
            throw new IllegalStateException(
                    "coexisting kinetic owner is inconsistent " + snapshot);
        }
        return snapshot;
    }

    private static BlockPos canonicalEndpointsForMotor() {
        RingGeometry geometry = ClientRingState.geometry();
        if (geometry == null) throw new IllegalStateException("missing geometry for motor owner");
        return new BlockPos(geometry.circumferenceBlocks() - 10, 120, 80);
    }

    private static String clientCurveSummary(Minecraft client, BlockPos first) {
        java.util.ArrayList<String> result = new java.util.ArrayList<>();
        for (int dx = -20; dx <= 20; dx++) {
            for (int z = 72; z <= 100; z++) {
                BlockPos owner = new BlockPos(first.getX() + dx, 120, z);
                Object track = client.level.getBlockEntity(owner);
                if (track == null || !track.getClass().getName().equals(
                        "com.simibubi.create.content.trains.track.TrackBlockEntity")) continue;
                try {
                    Object raw = track.getClass().getMethod("getConnections").invoke(track);
                    if (!(raw instanceof java.util.Map<?, ?> connections)
                            || connections.isEmpty()) continue;
                    for (var entry : connections.entrySet()) {
                        Object connection = entry.getValue();
                        result.add(owner.toShortString() + "->" + entry.getKey()
                                + ":primary=" + connection.getClass()
                                        .getMethod("isPrimary").invoke(connection)
                                + ":starts=" + readField(connection, "starts"));
                    }
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException(
                            "exact TrackBlockEntity connection fields are unavailable", failure);
                }
            }
        }
        return String.join(";", result);
    }

    private static Object readField(Object owner, String name)
            throws ReflectiveOperationException {
        java.lang.reflect.Field field = owner.getClass().getField(name);
        return field.get(owner);
    }

    private record ClientOwner(
            BlockPos owner, BlockPos key, BlockEntity blockEntity,
            BlockEntityVisual<?> visual) { }

    private void advance(int next) {
        stage = next;
        stageTicks = 0;
    }

    private static boolean finish(Minecraft client, boolean passed, String detail) {
        client.options.keyUp.setDown(false);
        RingWorldMod.LOGGER.info("[create-train-curve-c3] result={} {}", passed, detail);
        client.stop();
        return true;
    }
}
