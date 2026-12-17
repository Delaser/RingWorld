package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.client.mixin.ConfirmScreenAccessor;
import dev.ringworld.client.mixin.CreateWorldScreenInvoker;
import dev.ringworld.world.AtlasPregenerationAction;
import dev.ringworld.world.AtlasPregenerationState;
import dev.ringworld.world.AtlasPregenerationStatus;
import dev.ringworld.world.RingTerrainNoiseMapping;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingLodQuality;
import dev.ringworld.world.RingRenderProfile;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingTerrainPreviewStage;
import dev.ringworld.world.RingWallStyle;
import dev.ringworld.world.RingWorldSettings;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import dev.ringworld.client.compat.Screenshot;
import dev.ringworld.client.compat.ClientWorldLifecycle;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in real-client GUI-scale-4 acceptance fixture for the player atlas map. */
public final class AtlasPregenerationUiTestClient {
    public static final String ENABLE_PROPERTY = "ringworld.atlasUiTest";
    public static final String OPTIONAL_VISUAL_PROPERTY = "ringworld.optionalVisualSmoke";
    public static final String EXPECTED_BUILD_LABEL_PROPERTY = "ringworld.atlasUiExpectedBuildLabel";
    private static final int SETTLE_FRAMES = 3;
    private static final int PARTIAL_HANDOFF_SETTLE_FRAMES = 60;
    private static final int PARTIAL_HANDOFF_VIEW_DISTANCE_CHUNKS = 6;
    private static final int PARTIAL_HANDOFF_FOV = 70;
    private static final long PARTIAL_HANDOFF_DAY_TIME = 6_000L;
    private static final double PROGRESSIVE_CAPTURE_COMPLETION = 0.25;
    private static final int TIMEOUT_TICKS = 14_400;
    private static final int DISCONNECT_TIMEOUT_TICKS = 200;
    private long renderedFrames;
    private long readyAfterFrame;
    private final RingCaptureStateBarrier stateCaptureBarrier = new RingCaptureStateBarrier(SETTLE_FRAMES);
    private int stage;
    private int ticks;
    private boolean capturedInitial;
    private int buildingStage;
    private long buildingUpdatesBeforeStaleRequest;
    private int buildingStaleRequestTick;
    private int correctionStage;
    private boolean displayTabRequested, displayTabCaptured, technicalRequested, technicalCaptured;
    private boolean finalCaptureSaved;
    private long revisionBeforeEdit;
    private int editedCellColumn;
    private int editedCellRow;
    private int editedBlockX;
    private int editedBlockZ;
    private boolean worldScreenOpened;
    private boolean worldStarted;
    private int menuTicks;
    private String lastMenuScreen = "";
    private boolean clientReadyLogged;
    private int disconnectTicks;
    private boolean disconnectInProgress;
    private boolean partialSetupRequested;
    private volatile boolean partialSetupComplete;
    private volatile String partialSetupFailure;
    private boolean partialCaptureSettling;
    private boolean capturePolicyLogged;
    private final OptionalVisualPhase optionalVisual = new OptionalVisualPhase();

    public boolean enabled() {
        return Boolean.getBoolean(ENABLE_PROPERTY) || optionalVisualEnabled();
    }
    private boolean optionalVisualEnabled() {
        return Boolean.getBoolean(OPTIONAL_VISUAL_PROPERTY);
    }
    public void frameRendered() { renderedFrames++; }

    /**
     * Opens one disposable creative world for either loader's isolated UI
     * fixture. The map assertion itself never creates a second generation job.
     */
    public boolean startWorldIfEnabled(Minecraft client) {
        if (!enabled()) return false;
        // This fixture is launched unattended. Keep the integrated server
        // ticking after the final map screen closes so its revisioned block
        // placement/removal probe cannot be stranded by lost window focus.
        client.options.pauseOnLostFocus = false;
        if (client.level != null || worldStarted) return false;
        // Publish the fixture radius before login so the integrated server
        // actually supplies the entire window used by the handoff capture.
        client.options.renderDistance().set(PARTIAL_HANDOFF_VIEW_DISTANCE_CHUNKS);
        client.options.graphicsMode().set(GraphicsStatus.FANCY);
        client.options.cloudStatus().set(CloudStatus.OFF);
        client.options.fov().set(PARTIAL_HANDOFF_FOV);
        if (!capturePolicyLogged) {
            capturePolicyLogged = true;
            RingWorldMod.LOGGER.info(
                    "[atlas-ui-test] applied pre-login view distance={}, "
                            + "graphics=fancy, clouds=off, fov={}",
                    PARTIAL_HANDOFF_VIEW_DISTANCE_CHUNKS, PARTIAL_HANDOFF_FOV);
        }
        String currentScreen = client.screen == null ? "null" : client.screen.getClass().getName();
        if (!currentScreen.equals(lastMenuScreen)) {
            RingWorldMod.LOGGER.info("[atlas-ui-test] menu screen: {}", currentScreen);
            lastMenuScreen = currentScreen;
        }
        if (++menuTicks > 2_400) return fail(client,
                "timed out opening disposable world from " + currentScreen);
        if (!worldScreenOpened) {
            // Minecraft initially shows a GenericMessageScreen while its
            // title resources finish loading. openFresh invoked there can be
            // superseded by the later TitleScreen transition, leaving the
            // fixture waiting forever for an editor that was discarded.
            // The title screen can be present while the initial model and texture reload is still applying.
            if (!(client.screen instanceof TitleScreen) || client.getOverlay() != null) return true;
            RingWorldMod.LOGGER.info("[atlas-ui-test] opening fresh-world editor");
            CreateWorldScreen.openFresh(client, client.screen);
            worldScreenOpened = true;
            return true;
        }
        if (client.screen instanceof CreateWorldScreen screen) {
            WorldCreationUiState creator = screen.getUiState();
            creator.setName(optionalVisualEnabled()
                    ? OptionalVisualPhase.WORLD_NAME : "RingWorld Atlas UI Regression");
            creator.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            creator.setAllowCheats(true);
            creator.setSeed("-2162056627494116761");
            RingWorldMod.LOGGER.info("[atlas-ui-test] creating disposable world");
            ((CreateWorldScreenInvoker) screen).ringworld$createLevel();
            worldStarted = true;
        }
        return true;
    }

    public boolean tick(Minecraft client) {
        if (!enabled()) return false;
        if (optionalVisualEnabled()) return optionalVisual.tick(client);
        client.options.guiScale().set(4);
        if (++ticks > TIMEOUT_TICKS) return fail(client, "timed out before completion");
        // A normal integrated-server disconnect clears player/level before
        // this fixture may claim the final teardown evidence.
        if (stage == 18) return disconnectInProgress || verifyDisconnectClear(client);
        if (client.player == null) return false;
        AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
        switch (stage) {
            case 0 -> {
                // The first level frame may still be covered by ReceivingLevelScreen.
                // Minecraft ignores pauseGame until that screen has closed.
                if (client.screen != null || !verifyClientReady(client)) return true;
                client.pauseGame(false); arm(); stage++;
            }
            case 1 -> {
                if (!settled()) return true;
                if (!(client.screen instanceof PauseScreen)) return fail(client, "first pause menu did not open");
                capture(client, "atlas-ui-01-pause-menu", false);
                if (!clickPauseMap(client)) return fail(client, "pause menu did not open RingWorld Map");
                arm(); stage++;
            }
            case 2 -> {
                if (!(client.screen instanceof RingWorldMapScreen screen) || !settled()) return true;
                if (status == null) return true;
                String expectedBuildLabel = System.getProperty(EXPECTED_BUILD_LABEL_PROPERTY, "").trim();
                if (expectedBuildLabel.isEmpty()) {
                    return fail(client, "missing expected embedded build identity property");
                }
                if (!screen.buildLabelForAutomation().equals(expectedBuildLabel)) {
                    return fail(client, "map screen showed the wrong embedded build identity: "
                            + screen.buildLabelForAutomation() + " (expected " + expectedBuildLabel + ")");
                }
                if (!screen.worldgenLabelForAutomation().equals("Worldgen: annular-complete-v2 (4)")) {
                    return fail(client, "map screen showed the wrong persisted worldgen identity: "
                            + screen.worldgenLabelForAutomation());
                }
                if (!capturedInitial) {
                    var source = ClientRingState.terrainAtlas();
                    if (source == null) return true;
                    if (source.sampleStep() != 1) return fail(client, "server Atlas is not sampled every block");
                    RingClientLodTuning.select(null);
                    if (RingClientLodTuning.quality() != dev.ringworld.world.RingLodQuality.MEDIUM) {
                        return fail(client, "reset did not restore Medium client detail");
                    }
                    var settings = ClientRingState.generationSettings();
                    for (var expected : new dev.ringworld.world.RingLodQuality[]{
                            dev.ringworld.world.RingLodQuality.HIGH,
                            dev.ringworld.world.RingLodQuality.LOW,
                            dev.ringworld.world.RingLodQuality.MEDIUM}) {
                        screen.cycleDetailForAutomation();
                        if (RingClientLodTuning.quality() != expected
                                || ClientRingState.terrainAtlas() != source
                                || !ClientRingState.generationSettings().equals(settings)) {
                            return fail(client, "local detail cycle changed the shared Atlas or settings");
                        }
                    }

                    capture(client, "atlas-ui-02-map-initial", false);
                    capturedInitial = true;
                }
                if (buildingStage < 7) {
                    if (!exerciseBuildingPolicy(client, screen)) return false;
                    return true;
                }
                if (!displayTabRequested) {
                    screen.openDisplayForAutomation();
                    displayTabRequested = true;
                    arm();
                    return true;
                }
                if (!displayTabCaptured) {
                    if (!exerciseCorrectionControls(client, screen)) return false;
                    return true;
                }
                if (!technicalRequested) {
                    screen.toggleTechnicalForAutomation();
                    technicalRequested = true;
                    arm();
                    return true;
                }
                if (!technicalCaptured) {
                    capture(client, "atlas-ui-02-technical", false);
                    technicalCaptured = true;
                    screen.toggleTechnicalForAutomation();
                    arm();
                    return true;
                }
                if (status.progress().state() == AtlasPregenerationState.IDLE) {
                    screen.openStartConfirmationForAutomation(); arm(); stage++;
                } else if (status.progress().state() == AtlasPregenerationState.RUNNING) {
                    stage = 4; // Verify the automatic background handle is viewed, never duplicated.
                }
            }
            case 3 -> {
                if (!(client.screen instanceof ConfirmScreen confirm) || !settled()) return true;
                capture(client, "atlas-ui-03-confirm-cost", false);
                // Exercise the real affirmative widget/callback, not a direct packet.
                ((ConfirmScreenAccessor)confirm).ringworld$exitButtons().get(0).onPress(); arm(); stage++;
            }
            case 4 -> {
                if (!settledState(status, AtlasPregenerationState.RUNNING)) return true;
                capture(client, "atlas-ui-04-running", false);
                // The next capture is world-only evidence. Keep the map/UI
                // screenshots unchanged while excluding HUD pixels from the
                // terrain/proxy continuity measurement.
                client.options.hideGui = true;
                client.setScreen(null); arm(); stage++;
            }
            case 5 -> {
                if (!settled() || status == null
                        || status.progress().state() != AtlasPregenerationState.RUNNING
                        || status.progress().totalCells() == 0
                        || (double)status.progress().presentCells() / status.progress().totalCells()
                        < PROGRESSIVE_CAPTURE_COMPLETION) return true;
                AtlasPregenerationClientState.control(
                        status.worldHash(), AtlasPregenerationAction.PAUSE);
                arm(); stage++;
            }
            case 6 -> {
                if (status == null) return true;
                AtlasPregenerationState partialState = status.progress().state();
                if (partialState.isTerminal()) {
                    return fail(client, "Atlas generation reached " + partialState
                            + " before the partial handoff could be captured");
                }
                if (partialState != AtlasPregenerationState.PAUSED) return true;
                if (partialSetupFailure != null) {
                    return fail(client, partialSetupFailure);
                }
                RingGeometry geometry = ClientRingState.geometry();
                var atlas = ClientRingState.terrainAtlas();
                if (geometry == null || atlas == null || atlas.isComplete()) {
                    return fail(client, "partial handoff lost its incomplete Atlas");
                }
                double targetX = geometry.circumferenceBlocks() / 4.0;
                double targetZ = 0.5;
                if (!partialSetupRequested) {
                    partialSetupRequested = true;
                    RingIntegratedCaptureControl.execute(client, "partial Atlas handoff setup",
                            context -> {
                                RingIntegratedCaptureControl.normalizeEnvironment(
                                        context, 6_000, false);
                                RingIntegratedCaptureControl.teleport(
                                        context, targetX, 120.0, targetZ);
                            },
                            () -> partialSetupComplete = true,
                            detail -> partialSetupFailure = detail);
                    return true;
                }
                if (!partialSetupComplete) return true;
                boolean atPosition = Math.abs(geometry.shortestCircumferenceDelta(
                        targetX, client.player.getX())) < 1.5
                        && Math.abs(client.player.getY() - 120.0) < 1.5
                        && Math.abs(client.player.getZ() - targetZ) < 1.5;
                if (!atPosition) return true;
                int effectiveChunks = client.options.getEffectiveRenderDistance();
                int cameraChunkX = (int)Math.floor(client.player.getX()) >> 4;
                int cameraChunkZ = (int)Math.floor(client.player.getZ()) >> 4;
                int loadedPositiveX = contiguousLoadedChunks(
                        client, cameraChunkX, cameraChunkZ, 1, effectiveChunks);
                int loadedNegativeX = contiguousLoadedChunks(
                        client, cameraChunkX, cameraChunkZ, -1, effectiveChunks);
                if (effectiveChunks != PARTIAL_HANDOFF_VIEW_DISTANCE_CHUNKS
                        || loadedPositiveX != effectiveChunks
                        || loadedNegativeX != effectiveChunks
                        || !client.levelRenderer.hasRenderedAllChunks()
                        || !RingSurfaceTextureRenderer
                                .legacyStreamingWindowComplete()) return true;

                if (client.options.graphicsMode().get() != GraphicsStatus.FANCY
                        || client.options.cloudStatus().get() != CloudStatus.OFF
                        || client.options.fov().get() != PARTIAL_HANDOFF_FOV
                        || !client.options.hideGui) {
                    return fail(client, "partial handoff capture policy changed: graphics="
                            + client.options.graphicsMode().get() + ", clouds="
                            + client.options.cloudStatus().get() + ", fov="
                            + client.options.fov().get() + ", hudHidden="
                            + client.options.hideGui);
                }
                long dayTime = Math.floorMod(client.level.getDayTime(), 24_000L);
                float rainLevel = client.level.getRainLevel(1.0F);
                if (dayTime != PARTIAL_HANDOFF_DAY_TIME || rainLevel > 0.001F) {
                    partialCaptureSettling = false;
                    return true;
                }

                RingRenderProfile profile = RingRenderProfile.create(
                        geometry, effectiveChunks * 16.0);
                double targetDistance = profile.effectiveViewDistanceBlocks();
                float capturePitch = (float)geometry.pitchDegreesToIntrinsic(
                        client.player.getY(), ClientRingState.surfaceReferenceY(),
                        targetDistance, 0.0);
                client.player.setYRot(90.0F);
                client.player.setXRot(capturePitch);
                if (!partialCaptureSettling) {
                    partialCaptureSettling = true;
                    readyAfterFrame = renderedFrames + PARTIAL_HANDOFF_SETTLE_FRAMES;
                    return true;
                }
                if (!settled()) return true;
                if (!RingSurfaceTextureRenderer.legacyStreamingWindowComplete()) {
                    partialCaptureSettling = false;
                    return true;
                }

                float visibleCompletion =
                        RingSurfaceTextureRenderer.legacyProxyVisibleCompletion();
                float generationFog = RingSurfaceTextureRenderer.legacyProxyGenerationFog();
                float revealScale = RingSurfaceTextureRenderer.legacyProxyRevealScale();
                float expectedScale = 1.0F - generationFog;
                if (!(visibleCompletion > 0.0F && visibleCompletion < 0.95F)
                        || !(revealScale > 0.0F && revealScale < 0.95F)
                        || Math.abs(revealScale - expectedScale) > 0.01F) {
                    return fail(client, "partial handoff reveal envelope did not settle: "
                            + "visibleCompletion=" + visibleCompletion
                            + ", generationFog=" + generationFog
                            + ", revealScale=" + revealScale
                            + ", expectedScale=" + expectedScale);
                }
                RingWorldMod.LOGGER.info(
                        "[atlas-ui-test] partial-handoff requestedChunks={}, "
                                + "effectiveChunks={}, loadedX=+{}/-{}, presentCells={}, "
                                + "totalCells={}, visibleCompletion={}, generationFog={}, "
                                + "proxyRevealScale={}, streamingWindowComplete={}, pitch={}, "
                                + "graphics=fancy, clouds=off, hudHidden=true, fov={}, "
                                + "time={}, rain={}",
                        PARTIAL_HANDOFF_VIEW_DISTANCE_CHUNKS, effectiveChunks,
                        loadedPositiveX, loadedNegativeX,
                        status.progress().presentCells(), status.progress().totalCells(),
                        visibleCompletion, generationFog, revealScale, true, capturePitch,
                        PARTIAL_HANDOFF_FOV, dayTime, rainLevel);
                capture(client, "atlas-ui-05-progressive-handoff", false);
                AtlasPregenerationClientState.control(
                        status.worldHash(), AtlasPregenerationAction.RESUME);
                arm(); stage++;
            }
            case 7 -> {
                if (status == null || status.progress().state() != AtlasPregenerationState.RUNNING
                        || !settled()) return true;
                client.options.hideGui = false;
                if (!(client.screen instanceof PauseScreen)) {
                    client.pauseGame(false);
                    arm();
                    return true;
                }
                if (!clickPauseMap(client)) return fail(client, "pause menu did not reopen RingWorld Map");
                arm(); stage++;
            }
            case 8 -> {
                if (status == null || status.progress().state() != AtlasPregenerationState.RUNNING || !settled()) return true;
                capture(client, "atlas-ui-06-reopened", false);
                AtlasPregenerationClientState.control(status.worldHash(), AtlasPregenerationAction.PAUSE); arm(); stage++;
            }
            case 9 -> {
                if (!settledState(status, AtlasPregenerationState.PAUSED)) return true;
                capture(client, "atlas-ui-07-paused", false);
                AtlasPregenerationClientState.control(status.worldHash(), AtlasPregenerationAction.RESUME); arm(); stage++;
            }
            case 10 -> {
                if (!settledState(status, AtlasPregenerationState.RUNNING)) return true;
                capture(client, "atlas-ui-08-resumed", false);
                AtlasPregenerationClientState.control(status.worldHash(), AtlasPregenerationAction.CANCEL); arm(); stage++;
            }
            case 11 -> {
                if (!settledState(status, AtlasPregenerationState.CANCELLED)) return true;
                capture(client, "atlas-ui-09-cancelled", false);
                if (!(client.screen instanceof RingWorldMapScreen screen)) return true;
                Button retry = screen.children().stream().filter(Button.class::isInstance)
                        .map(Button.class::cast)
                        .filter(button -> button.getMessage().getString().contains("Retry Generate Entire Ring"))
                        .findFirst().orElse(null);
                if (retry == null) return fail(client, "retry button was not present after cancellation");
                retry.onPress(); arm(); stage++;
            }
            case 12 -> {
                if (!(client.screen instanceof ConfirmScreen confirm) || !settled()) return true;
                capture(client, "atlas-ui-10-retry-confirm", false);
                ((ConfirmScreenAccessor)confirm).ringworld$exitButtons().get(0).onPress(); arm(); stage++;
            }
            case 13 -> {
                if (status == null || status.progress().state() != AtlasPregenerationState.COMPLETE
                        || ClientRingState.terrainAtlas() == null
                        || !ClientRingState.terrainAtlas().isComplete()) return true;
                // Let RingWorldMapScreen consume the new status and rebuild
                // its widgets, and let the renderer perform its one detailed
                // texture/mesh transition, before accepting completion.
                arm(); stage++;
            }
            case 14 -> {
                if (!(client.screen instanceof RingWorldMapScreen) || !settled()) return true;
                if (!hasCompletedControls(client)) {
                    return fail(client, "completed screen retained an invalid action button");
                }
                capture(client, "atlas-ui-11-complete", true); arm(); stage++;
            }
            case 15 -> {
                if (!settled() || !finalCaptureSaved) return true;
                var atlas = ClientRingState.terrainAtlas();
                if (atlas == null) return fail(client, "complete atlas disappeared before revision test");
                client.setScreen(null);
                int step = atlas.sampleStep();
                editedCellColumn = atlas.geometry().wrapBlockX(client.player.getBlockX()) / step;
                editedCellRow = Math.floorDiv(client.player.getBlockZ() - atlas.geometry().minWidthZ(), step);
                editedCellRow = Math.max(0, Math.min(atlas.rows() - 1, editedCellRow));
                editedBlockX = editedCellColumn * step + step / 2;
                editedBlockZ = atlas.geometry().minWidthZ() + editedCellRow * step + step / 2;
                revisionBeforeEdit = atlas.revision();
                client.getConnection().sendCommand("setblock " + editedBlockX + " 200 " + editedBlockZ
                        + " minecraft:stone");
                stage++;
            }
            case 16 -> {
                var atlas = ClientRingState.terrainAtlas();
                if (atlas == null || atlas.revision() <= revisionBeforeEdit) return true;
                if (atlas.cellHeight(editedCellColumn, editedCellRow) != 201) return true;
                revisionBeforeEdit = atlas.revision();
                client.getConnection().sendCommand("setblock " + editedBlockX + " 200 " + editedBlockZ
                        + " minecraft:air");
                stage++;
            }
            case 17 -> {
                var atlas = ClientRingState.terrainAtlas();
                if (atlas == null || atlas.revision() <= revisionBeforeEdit) return true;
                if (atlas.cellHeight(editedCellColumn, editedCellRow) == 201) return true;
                RingWorldMod.LOGGER.info("[atlas-ui-test] requesting normal integrated-server disconnect after revision proof");
                stage++;
                disconnectInProgress = true;
                try {
                    ClientWorldLifecycle.disconnect(client,
                            Component.literal("Atlas UI revision proof complete"));
                } finally {
                    disconnectInProgress = false;
                }
            }
            default -> { }
        }
        return true;
    }

    private void arm() {
        readyAfterFrame = renderedFrames + SETTLE_FRAMES;
        stateCaptureBarrier.reset();
    }
    private boolean settled() { return renderedFrames >= readyAfterFrame; }

    private boolean settledState(AtlasPregenerationStatus status, AtlasPregenerationState expected) {
        return settled() && stateCaptureBarrier.ready(status == null ? null : status.progress().state(),
                expected, renderedFrames);
    }

    /**
     * This runs only after the real integrated world has connected and at
     * least one level frame has rendered. The server log separately proves
     * acceptance of the format-3 acknowledgement; this client proof binds the
     * resulting state to the fresh mapping-4 world actually being rendered.
     */
    /** Actual widgets and payload round trips; a stale layout cannot change the world. */
    private boolean exerciseBuildingPolicy(Minecraft client, RingWorldMapScreen screen) {
        switch (buildingStage) {
            case 0 -> {
                if (!ClientRingState.canControlBuilding() || ClientRingState.buildingSettingsUpdates() == 0) return true;
                if (!ClientRingState.outsideBuilding()) return fail(client, "new world outside-building default is off");
                screen.openWorldForAutomation();
                buildingStage++; arm();
            }
            case 1 -> {
                capture(client, "atlas-ui-02-world-on", false);
                pressBuildingToggle(screen);
                buildingStage++; arm();
            }
            case 2 -> {
                if (ClientRingState.outsideBuilding()) return true;
                screen.openWorldForAutomation();
                buildingStage++; arm();
            }
            case 3 -> {
                capture(client, "atlas-ui-02-world-off", false);
                buildingUpdatesBeforeStaleRequest = ClientRingState.buildingSettingsUpdates();
                buildingStaleRequestTick = ticks;
                RingClientPayloadTransport.send(new dev.ringworld.net.RingBuildingControlPayload(
                        ClientRingState.layoutFingerprint() ^ 1L, true));
                buildingStage++; arm();
            }
            case 4 -> {
                if (ClientRingState.buildingSettingsUpdates() <= buildingUpdatesBeforeStaleRequest) return true;
                if (ticks - buildingStaleRequestTick < 20) return true;
                if (ClientRingState.outsideBuilding()) return fail(client, "stale fingerprint changed outside-building policy");
                pressBuildingToggle(screen);
                buildingStage++; arm();
            }
            case 5 -> {
                if (!ClientRingState.outsideBuilding()) return true;
                screen.openWorldForAutomation();
                buildingStage++; arm();
            }
            case 6 -> {
                capture(client, "atlas-ui-02-world-restored", false);
                RingWorldMod.LOGGER.info("[atlas-ui-test] building-policy widgets=on-off-on staleFingerprint=rejected");
                screen.openGenerationForAutomation();
                buildingStage++; arm();
            }
            default -> throw new IllegalStateException("unexpected building fixture stage");
        }
        return true;
    }

    private boolean exerciseCorrectionControls(Minecraft client, RingWorldMapScreen screen) {
        switch (correctionStage) {
            case 0 -> {
                if (!RingDistortionTuning.enabled() || RingDistortionTuning.chunks() != 3)
                    return fail(client, "nearby correction did not start on at three chunks");
                capture(client, "atlas-ui-02-display", false);
                pressButtonPrefix(screen, "Nearby block correction:");
            }
            case 1 -> {
                if (RingDistortionTuning.enabled()) return fail(client, "correction widget did not turn off");
                capture(client, "atlas-ui-02-correction-off", false);
                pressButtonPrefix(screen, "Nearby block correction:");
                for (int i = 0; i < 5; i++) pressButtonPrefix(screen, "Correction distance:");
                if (RingDistortionTuning.chunks() != 8) return fail(client, "correction widget did not reach eight chunks");
            }
            case 2 -> {
                capture(client, "atlas-ui-02-correction-eight", false);
                pressButtonPrefix(screen, "Correction distance:");
                if (RingDistortionTuning.chunks() != 1) return fail(client, "correction widget did not wrap to one chunk");
            }
            case 3 -> {
                capture(client, "atlas-ui-02-correction-one", false);
                pressButtonPrefix(screen, "Correction distance:");
                pressButtonPrefix(screen, "Correction distance:");
            }
            case 4 -> {
                if (!RingDistortionTuning.enabled() || RingDistortionTuning.chunks() != 3)
                    return fail(client, "correction defaults were not restored");
                capture(client, "atlas-ui-02-correction-restored", false);
                pressButtonPrefix(screen, "Detail information");
            }
            case 5 -> {
                capture(client, "atlas-ui-02-display-details", false);
                pressButtonPrefix(screen, "Hide detail information");
            }
            case 6 -> {
                RingWorldMod.LOGGER.info("[atlas-ui-test] correction-controls toggle=true distances=1,3,8 defaults=restored");
                displayTabCaptured = true;
                screen.openGenerationForAutomation();
            }
            default -> throw new IllegalStateException("unexpected correction fixture stage");
        }
        correctionStage++; arm();
        return true;
    }

    private static void pressBuildingToggle(RingWorldMapScreen screen) {
        pressButtonPrefix(screen, "Outside building:");
    }

    private static void pressButtonPrefix(RingWorldMapScreen screen, String prefix) {
        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().startsWith(prefix)) {
                if (!button.active) throw new IllegalStateException("fixture button is disabled: " + prefix);
                button.onPress();
                return;
            }
        }
        throw new IllegalStateException("fixture button is missing: " + prefix);
    }

    private boolean verifyClientReady(Minecraft client) {
        if (client.level == null || client.getSingleplayerServer() == null || renderedFrames == 0) {
            return false;
        }
        if (ClientRingState.geometry() == null || ClientRingState.layoutFingerprint() == 0L) {
            return false;
        }
        if (RingWorldSettings.FORMAT_VERSION != 5
                || ClientRingState.terrainNoiseMapping() != RingTerrainNoiseMapping.CURRENT) {
            fail(client, "live settings identity was not format-5/mapping-4");
            return false;
        }
        if (!clientReadyLogged) {
            clientReadyLogged = true;
            RingWorldMod.LOGGER.info("[atlas-ui-test] client-ready renderedFrames={}", renderedFrames);
            RingWorldMod.LOGGER.info("[atlas-ui-test] settings-v5-mapping-4 fingerprint={}",
                    Long.toUnsignedString(ClientRingState.layoutFingerprint(), 16));
        }
        return true;
    }

    private boolean verifyDisconnectClear(Minecraft client) {
        if (client.level != null || client.getSingleplayerServer() != null) {
            if (++disconnectTicks <= DISCONNECT_TIMEOUT_TICKS) return true;
            return fail(client, "normal disconnect did not complete");
        }
        if (!RingWorldClientSession.isCleared()) {
            if (++disconnectTicks <= DISCONNECT_TIMEOUT_TICKS) return true;
            return fail(client, "normal disconnect did not clear RingWorld client state");
        }
        RingWorldMod.LOGGER.info("[atlas-ui-test] disconnect-clear client-session=true");
        RingWorldMod.LOGGER.info("[atlas-ui-test] PASS: GUI scale 4 progressive-handoff/confirmation/running/background/reopen/pause/resume/cancel/retry/complete/revisioned-edit/normal-disconnect");
        client.stop();
        stage++;
        return true;
    }
    private static boolean fail(Minecraft client, String reason) {
        RingWorldMod.LOGGER.error("[atlas-ui-test] FAIL: {}", reason);
        client.stop();
        return true;
    }
    private static boolean hasCompletedControls(Minecraft client) {
        return client.screen instanceof RingWorldMapScreen
                && client.screen.children().stream().filter(Button.class::isInstance)
                .map(Button.class::cast).noneMatch(button -> button.getMessage().getString().startsWith("Start generation")
                    || button.getMessage().getString().startsWith("Resume generation")
                    || button.getMessage().getString().startsWith("Pause generation")
                    || button.getMessage().getString().startsWith("Stop generation"));
    }
    private static int contiguousLoadedChunks(Minecraft client, int cameraChunkX,
                                              int cameraChunkZ, int stepX, int limit) {
        int loaded = 0;
        while (loaded < limit && client.level.getChunkSource().hasChunk(
                cameraChunkX + stepX * (loaded + 1), cameraChunkZ)) {
            loaded++;
        }
        return loaded;
    }
    private static boolean clickPauseMap(Minecraft client) {
        if (!(client.screen instanceof PauseScreen pause)) return false;
        var entries = pause.children().stream().filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> button.active && button.visible && button.getMessage().getString().equals("RingWorld Map"))
                .toList();
        if (entries.size() != 1) return false;
        Button button = entries.get(0);
        // Vanilla's first-run tutorial can cover the top-right 160 x 32 without intercepting clicks.
        if (button.getX() + button.getWidth() > pause.width - 160 && button.getY() < 32) return false;
        double x = button.getX() + button.getWidth() / 2.0;
        double y = button.getY() + button.getHeight() / 2.0;
        boolean handled = pause.mouseClicked(x, y, 0);
        pause.mouseReleased(x, y, 0);
        return handled && client.screen instanceof RingWorldMapScreen;
    }

    private void capture(Minecraft client, String name, boolean finalCapture) {
        if (name.equals("atlas-ui-04-running") || name.equals("atlas-ui-07-paused")
                || name.equals("atlas-ui-08-resumed") || name.equals("atlas-ui-09-cancelled")) {
            var status = AtlasPregenerationClientState.status().orElseThrow();
            RingWorldMod.LOGGER.info("[atlas-ui-test] rendered-state capture={} state={} acknowledgedFrame={} captureFrame={}",
                    name, status.progress().state(), stateCaptureBarrier.firstObservedFrame(), renderedFrames);
        }
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), 1, message -> {
            if (finalCapture) finalCaptureSaved = true;
            RingWorldMod.LOGGER.info("[atlas-ui-test] screenshot {}: {}", name, message.getString());
        });
    }

    /** Optional, compact world-render phase over this fixture's existing safe-small world. */
    private final class OptionalVisualPhase {
        private static final String WORLD_NAME = "RingWorld Optional Visual Smoke";
        private static final int SETTLE_FRAMES = 60;
        private static final int TIMEOUT_TICKS = 36_000;
        private static final int DISCONNECT_TIMEOUT_TICKS = 400;
        private static final RingWallStyle EXPECTED_WALL = RingWallStyle.custom(
                9, RingWallStyle.Palette.INDUSTRIAL,
                RingWallStyle.Pattern.ENGINEERED, 37);
        private static final dev.ringworld.world.RingWorldGenerationSettings EXPECTED_GENERATION =
                new dev.ringworld.world.RingWorldGenerationSettings(
                        dev.ringworld.world.RingAtlasFidelity.HIGH,
                        dev.ringworld.world.RingWorldLayout.ARCHIPELAGO, true, true, 1);

        private VisualStage visualStage = VisualStage.WAIT_READY;
        private VisualStage afterScreenshot;
        private long visualReadyAfterFrame;
        private long reopenRequestedFrame;
        private int visualTicks;
        private int visualStageTicks;
        private int savedViewTicks;
        private int lastPoseRequestTick;
        private int poseRequests;
        private RingLodQuality previousQuality;
        private int previousRenderDistance;
        private int screenshotRequests;
        private int screenshotWrites;
        private int latestPreviewStage = -1;
        private boolean partialCaptureSaved;
        private boolean captureSettling;
        private boolean operationRequested;
        private volatile boolean operationComplete;
        private volatile String operationFailure;
        private boolean reopenRequested;
        private int disconnectCount;
        private Path firstStopData;
        private int lightColumn;
        private int lightRow;
        private int baselineBlockLight;
        private BlockPos lightPosition;
        private long revisionBeforeLightChange;
        private long lightCaptureAfterNanos;

        private boolean tick(Minecraft client) {
            // Fabric invokes startWorldIfEnabled only after an unhandled
            // client tick. Preserve that existing Atlas fixture handoff until
            // Create World has actually been invoked; NeoForge calls the same
            // opener explicitly before tick.
            if (!worldStarted && client.player == null) return false;
            client.options.hideGui = true;
            if (++visualTicks > TIMEOUT_TICKS) return visualFail(client,
                    "timed out in stage " + visualStage);
            visualStageTicks++;
            if (operationFailure != null) return visualFail(client, operationFailure);
            observePreviewStage();
            if (client.screen instanceof PauseScreen) client.setScreen(null);

            switch (visualStage) {
                case WAIT_READY -> visualWaitReady(client);
                case WAIT_PREVIEW -> visualWaitPreview(client);
                case WAIT_PARTIAL_PAUSE -> visualWaitPartialPause(client);
                case PARTIAL_POSE -> visualPartialPose(client);
                case WAIT_COMPLETE -> visualWaitComplete(client);
                case COMPLETE_TERRAIN_POSE -> visualCompleteTerrainPose(client);
                case LOW_SAVED_VIEW -> visualLowView(client, false);
                case LOW_SHORE_VIEW -> visualLowView(client, true);
                case RESTORE_VIEW -> {
                    RingClientLodTuning.select(previousQuality);
                    client.options.renderDistance().set(previousRenderDistance);
                    visualAdvance(VisualStage.WALL_INNER_POSE);
                }
                case WALL_INNER_POSE -> visualWallPose(client, true);
                case WALL_OUTER_POSE -> visualWallPose(client, false);
                case APPLY_NIGHT_LARGE -> visualApplyNightLarge(client);
                case LIGHT_ON -> visualSetLight(client, true);
                case LIGHT_ON_POSE -> visualLightPose(client, true);
                case LIGHT_OFF -> visualSetLight(client, false);
                case LIGHT_OFF_POSE -> visualLightPose(client, false);
                case APPLY_VOID_NONE -> visualApplyVoidNone(client);
                case VOID_POSE -> visualVoidPose(client, false);
                case SCREENSHOT_PENDING -> visualWaitScreenshot();
                case FIRST_DISCONNECT -> visualDisconnect(client, false);
                case WAIT_FIRST_CLEAR -> visualWaitClear(client, false);
                case REOPEN -> visualReopen(client);
                case WAIT_REOPEN_READY -> visualWaitReopenReady(client);
                case REOPEN_POSE -> visualVoidPose(client, true);
                case FINAL_DISCONNECT -> visualDisconnect(client, true);
                case WAIT_FINAL_CLEAR -> visualWaitClear(client, true);
                case DONE -> { }
            }
            return true;
        }

        private void visualWaitReady(Minecraft client) {
            if (client.player == null || client.level == null
                    || client.getSingleplayerServer() == null || renderedFrames == 0) return;
            RingGeometry geometry = ClientRingState.geometry();
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
            if (geometry == null || atlas == null || status == null) return;
            if (!EXPECTED_GENERATION.equals(ClientRingState.generationSettings())) {
                visualFail(client, "generation settings mismatch: " + ClientRingState.generationSettings());
                return;
            }
            if (!EXPECTED_WALL.equals(ClientRingState.wallStyle())) {
                visualFail(client, "saved custom wall style mismatch: "
                        + ClientRingState.wallStyle());
                return;
            }
            if (!RingSkyProfile.DEFAULT.equals(ClientRingState.skyProfile())) {
                visualFail(client, "initial sky profile was not Atmosphere+Small: "
                        + ClientRingState.skyProfile());
                return;
            }
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] client-ready worldHash={} wall={} sky={}+{}",
                    Long.toUnsignedString(atlas.worldHash(), 16),
                    ClientRingState.wallStyle().conciseLabel(),
                    ClientRingState.skyProfile().backdrop(),
                    ClientRingState.skyProfile().lightSource());
            if (status.progress().state() == AtlasPregenerationState.IDLE) {
                AtlasPregenerationClientState.control(
                        status.worldHash(), AtlasPregenerationAction.START);
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] requested one safe-small Atlas generation");
            }
            visualAdvance(VisualStage.WAIT_PREVIEW);
        }

        private void visualWaitPreview(Minecraft client) {
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
            if (atlas == null || status == null) return;
            if (atlas.isComplete()
                    || status.progress().state() == AtlasPregenerationState.COMPLETE) {
                visualFail(client, "Atlas completed before mandatory staged-preview capture; "
                        + "latestStage=" + previewLabel(latestPreviewStage)
                        + ", presentCells=" + atlas.presentCount()
                        + "/" + atlas.cellCount());
                return;
            }
            if (status.progress().state() != AtlasPregenerationState.RUNNING
                    || atlas.presentCount() == 0
                    || ClientRingState.terrainPreview() == null) return;
            AtlasPregenerationClientState.control(
                    status.worldHash(), AtlasPregenerationAction.PAUSE);
            visualAdvance(VisualStage.WAIT_PARTIAL_PAUSE);
        }

        private void visualWaitPartialPause(Minecraft client) {
            AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            if (status == null || atlas == null) return;
            if (atlas.isComplete() || status.progress().state().isTerminal()) {
                visualFail(client, "Atlas reached " + status.progress().state()
                        + " before mandatory staged-preview pause; latestStage="
                        + previewLabel(latestPreviewStage) + ", presentCells="
                        + atlas.presentCount() + "/" + atlas.cellCount());
                return;
            }
            if (status.progress().state() == AtlasPregenerationState.PAUSED) {
                visualAdvance(VisualStage.PARTIAL_POSE);
            }
        }

        private void visualPartialPose(Minecraft client) {
            RingGeometry geometry = ClientRingState.geometry();
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
            if (geometry == null || atlas == null || status == null
                    || client.player == null) return;
            if (atlas.isComplete()) {
                visualFail(client,
                        "Atlas completed during mandatory staged-preview pose");
                return;
            }
            double x = geometry.circumferenceBlocks() / 4.0;
            double y = 120.0;
            if (!visualEnsurePose(client, "partial preview", x, y, 0.5,
                    6_000, 90.0F, visualTangentPitch(geometry, y))) return;
            float visible = RingSurfaceTextureRenderer.legacyProxyVisibleCompletion();
            float fog = RingSurfaceTextureRenderer.legacyProxyGenerationFog();
            float reveal = RingSurfaceTextureRenderer.legacyProxyRevealScale();
            if (!(visible > 0.0F && visible < 1.0F) || !(reveal > 0.0F)) {
                visualFail(client,
                        "incomplete preview renderer did not become visible: completion="
                                + visible + ", fog=" + fog + ", reveal=" + reveal);
                return;
            }
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] partial-preview stage={} presentCells={}/{} "
                            + "visibleCompletion={} generationFog={} reveal={} "
                            + "mixinRender=true shaderDraw=true",
                    previewLabel(latestPreviewStage),
                    atlas.presentCount(), atlas.cellCount(), visible, fog, reveal);
            partialCaptureSaved = true;
            AtlasPregenerationClientState.control(
                    status.worldHash(), AtlasPregenerationAction.RESUME);
            visualCapture(client, "optional-visual-01-partial-preview",
                    VisualStage.WAIT_COMPLETE);
        }

        private void visualWaitComplete(Minecraft client) {
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
            if (atlas == null || status == null
                    || status.progress().state() != AtlasPregenerationState.COMPLETE
                    || !atlas.isComplete()) return;
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] complete-atlas cells={}/{} revision={} "
                            + "latestPreviewStage={} partialCapture={}",
                    atlas.presentCount(), atlas.cellCount(), atlas.revision(),
                    previewLabel(latestPreviewStage), partialCaptureSaved);
            if (atlas.sampleStep() != 1) {
                visualFail(client, "Master Atlas source did not use one-block samples"); return;
            }
            if (!operationRequested) {
                visualRequestServerOperation(client, "new feature generation verification", context -> {
                    var settings = RingWorldSettings.get(context.world());
                    if (!EXPECTED_GENERATION.equals(settings.generationSettings()))
                        throw new IllegalStateException("server generation settings mismatch");
                    var policy = dev.ringworld.world.RingStructurePolicy.get(context.world());
                    if (!policy.increasesStructureDensity())
                        throw new IllegalStateException("more-structures policy missing");
                    var macro = new dev.ringworld.world.RingMacroTerrain(
                            settings.geometry(), settings.generatorSeed(), settings.generationSettings());
                    int waterColumns = 0;
                    for (int x = 0; x < settings.circumferenceBlocks(); x += 64) {
                        int z = (int)Math.round(macro.riverCenterZ(x));
                        var pos = new BlockPos(x, 62, z);
                        if (context.world().getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) waterColumns++;
                    }
                    if (waterColumns < 24) throw new IllegalStateException(
                            "river centerline water missing: " + waterColumns + "/32 columns");
                    RingWorldMod.LOGGER.info("[optional-visual-smoke] new-features generation=ARCHIPELAGO riverWater={}/32 moreStructures=true atlasStep=1", waterColumns);
                });
                return;
            }
            if (!operationComplete) return;
            visualAdvance(VisualStage.COMPLETE_TERRAIN_POSE);
        }

        private void visualCompleteTerrainPose(Minecraft client) {
            RingGeometry geometry = ClientRingState.geometry();
            if (geometry == null || client.player == null) return;
            double y = 120.0;
            if (!visualEnsurePose(client, "complete terrain",
                    geometry.circumferenceBlocks() / 4.0, y, 0.5,
                    6_000, 90.0F, visualTangentPitch(geometry, y))) return;
            if (!visualRequireProfile(client, RingSkyProfile.Backdrop.ATMOSPHERE,
                    RingSkyProfile.LightSource.SMALL, "complete terrain")) return;
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] renderer-runtime completeAtlas=true "
                            + "mixinRender=true shaderDraw=true profile=ATMOSPHERE+SMALL");
            visualCapture(client, "optional-visual-02-complete-atmosphere-small",
                    VisualStage.LOW_SAVED_VIEW);
        }

        private void visualLowView(Minecraft client, boolean shore) {
            if (client.player == null || ClientRingState.geometry() == null) return;
            if (!shore && !operationRequested) {
                previousQuality = RingClientLodTuning.quality();
                previousRenderDistance = client.options.renderDistance().get();
                RingClientLodTuning.select(RingLodQuality.LOW);
                client.options.renderDistance().set(10);
            }
            // The reference pose is inside stone in this 1.20.1 fixture. Keep it and
            // also measure the nearest forward-facing clear water column with the same eye height.
            var feet = shore ? new net.minecraft.world.phys.Vec3(31.5, 64.0, 18.5)
                    : new net.minecraft.world.phys.Vec3(28.5, 64.0, 11.5);
            if (!visualEnsurePose(client, "Low " + (shore ? "shore" : "saved view"),
                    feet.x, feet.y, feet.z, 6_000, 0.0F, 0.0F)
                    || client.player.position().distanceToSqr(feet) > 0.0001
                    || !client.player.isCreative() || client.screen != null
                    || client.options.getEffectiveRenderDistance() != 10
                    || client.options.cloudStatus().get() != CloudStatus.OFF
                    || RingClientLodTuning.quality() != RingLodQuality.LOW) {
                savedViewTicks = 0;
                return;
            }
            if (++savedViewTicks < 160) return;
            boolean displayReady = RingSurfaceTextureRenderer.displayReady();
            boolean compiled = RingSurfaceTextureRenderer.lastVisibleSectionsCompiled();
            boolean windowComplete = RingSurfaceTextureRenderer.legacyStreamingWindowComplete();
            if (savedViewTicks == 160) {
                RingWorldMod.LOGGER.info("[optional-visual-smoke] initial Low {} at 160 ticks: "
                                + "displayReady={} sectionsCompiled={} windowComplete={}",
                        shore ? "shore" : "saved view", displayReady, compiled, windowComplete);
            }
            if (!displayReady || !compiled || !windowComplete) {
                if (savedViewTicks >= 600) visualFail(client, "Low " + (shore ? "shore" : "saved view")
                        + " did not settle in 600 ticks: displayReady=" + displayReady
                        + ", sectionsCompiled=" + compiled + ", windowComplete=" + windowComplete);
                return;
            }
            if (shore && (!client.level.getBlockState(BlockPos.containing(client.player.getEyePosition())).isAir()
                    || !client.level.getFluidState(BlockPos.containing(feet).below(2)).is(net.minecraft.tags.FluidTags.WATER))) {
                visualFail(client, "Low shore control needs a clear eye above water");
                return;
            }
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] {} sectionsCompiled={} windowComplete={} "
                            + "floorStart={} floorOpaque={} feet={} yaw={} pitch={} effectiveChunks={} ticks={}",
                    shore ? "low-shore-view" : "low-saved-view",
                    compiled, windowComplete, RingSurfaceTextureRenderer.legacyStreamingFadeStartBlocks(),
                    RingSurfaceTextureRenderer.legacyStreamingOpaqueFromBlocks(), client.player.position(),
                    client.player.getYRot(), client.player.getXRot(),
                    client.options.getEffectiveRenderDistance(), savedViewTicks);
            savedViewTicks = 0;
            if (shore) visualCapture(client, "optional-visual-10-low-shore-view", VisualStage.RESTORE_VIEW);
            else visualCapture(client, "optional-visual-09-low-saved-view", VisualStage.LOW_SHORE_VIEW);
        }

        private void visualWallPose(Minecraft client, boolean inner) {
            RingGeometry geometry = ClientRingState.geometry();
            if (geometry == null || client.player == null || client.level == null) return;
            int thickness = ClientRingState.wallStyle().thicknessBlocks();
            double x = 2.0;
            double y = client.level.getMinBuildHeight()
                    + ClientRingState.wallHeightBlocks() + 12.0;
            double z = inner
                    ? geometry.minWidthZ() + thickness + 16.5
                    : geometry.minWidthZ() - 16.5;
            String face = inner ? "inner-top" : "outer-top";
            if (!visualEnsurePose(client, "custom wall " + face, x, y, z,
                    6_000, inner ? 135.0F : 45.0F, 20.0F)) return;
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] custom-wall face={} seamX={} thickness={} "
                            + "palette={} pattern={} decay={} continuity=true",
                    face, x, thickness, ClientRingState.wallStyle().palette(),
                    ClientRingState.wallStyle().pattern(),
                    ClientRingState.wallStyle().decayPercent());
            visualCapture(client, inner
                            ? "optional-visual-03-custom-wall-inner-top-seam"
                            : "optional-visual-04-custom-wall-outer-top-seam",
                    inner ? VisualStage.WALL_OUTER_POSE
                            : VisualStage.APPLY_NIGHT_LARGE);
        }

        private void visualApplyNightLarge(Minecraft client) {
            if (client.getConnection() == null) return;
            RingSkyProfile profile = ClientRingState.skyProfile();
            if (profile.backdrop() == RingSkyProfile.Backdrop.NIGHT
                    && profile.lightSource() == RingSkyProfile.LightSource.LARGE) {
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] live-profile commands=sky-night,sun-large "
                                + "applied=NIGHT+LARGE");
                visualAdvance(VisualStage.LIGHT_ON);
                return;
            }
            if (!operationRequested) {
                operationRequested = true;
                client.getConnection().sendCommand("ringworld sky night");
                client.getConnection().sendCommand("ringworld sun large");
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] sent live /ringworld sky night and "
                                + "/ringworld sun large");
            }
        }

        private void visualSetLight(Minecraft client, boolean lit) {
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            RingGeometry geometry = ClientRingState.geometry();
            if (atlas == null || geometry == null || client.player == null) return;
            if (!operationRequested) {
                if (lightPosition == null) selectUnlitCell(atlas, geometry);
                int y = lit ? atlas.cellHeight(lightColumn, lightRow)
                        : lightPosition.getY();
                lightPosition = new BlockPos(lightPosition.getX(), y, lightPosition.getZ());
                revisionBeforeLightChange = atlas.revision();
                visualRequestServerOperation(client,
                        "set authored block light " + lit,
                        context -> {
                            context.world().setChunkForced(lightPosition.getX() >> 4,
                                    lightPosition.getZ() >> 4, true);
                            context.world().setBlockAndUpdate(lightPosition.below(), lit
                                    ? Blocks.REDSTONE_BLOCK.defaultBlockState()
                                    : Blocks.STONE.defaultBlockState());
                            context.world().setBlockAndUpdate(lightPosition,
                                    Blocks.REDSTONE_LAMP.defaultBlockState()
                                            .setValue(RedstoneLampBlock.LIT, lit));
                        });
                return;
            }
            if (!operationComplete) return;
            int observed = atlas.cellBlockLight(lightColumn, lightRow);
            boolean lightReady = lit
                    ? observed > baselineBlockLight
                    : observed == baselineBlockLight;
            if (atlas.revision() <= revisionBeforeLightChange || !lightReady) {
                if (visualStageTicks > 1200) visualFail(client,
                        "lamp revision did not converge: lit=" + lit + " cell=" + lightColumn + "," + lightRow
                                + " observed=" + observed + " revision=" + atlas.revision());
                return;
            }
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] authored-block-light lit={} position={} "
                            + "cell={},{} blockLight={} baseline={} revision={}",
                    lit, lightPosition, lightColumn, lightRow, observed,
                    baselineBlockLight, atlas.revision());
            // Complete Atlas updates coalesce for up to ten seconds before
            // the asynchronous upload and 750 ms texture morph. Frame counts
            // alone can finish before even the three-second quiet window.
            lightCaptureAfterNanos = System.nanoTime() + 12_000_000_000L;
            visualAdvance(lit ? VisualStage.LIGHT_ON_POSE
                    : VisualStage.LIGHT_OFF_POSE);
        }

        private void selectUnlitCell(RingTerrainAtlas atlas, RingGeometry geometry) {
            int preferred = (geometry.circumferenceBlocks() / 2) / atlas.sampleStep();
            lightRow = net.minecraft.util.Mth.clamp(
                    Math.floorDiv(-geometry.minWidthZ(), atlas.sampleStep()),
                    0, atlas.rows() - 1);
            lightColumn = -1;
            for (int offset = 0; offset < atlas.columns(); offset++) {
                int candidate = Math.floorMod(preferred + offset, atlas.columns());
                if (atlas.cellBlockLight(candidate, lightRow) == 0) {
                    lightColumn = candidate;
                    break;
                }
            }
            if (lightColumn < 0) lightColumn = net.minecraft.util.Mth.clamp(
                    preferred, 0, atlas.columns() - 1);
            baselineBlockLight = atlas.cellBlockLight(lightColumn, lightRow);
            int x = lightColumn * atlas.sampleStep() + atlas.sampleStep() / 2;
            int z = geometry.minWidthZ() + lightRow * atlas.sampleStep()
                    + atlas.sampleStep() / 2;
            lightPosition = new BlockPos(x, atlas.cellHeight(lightColumn, lightRow), z);
        }

        private void visualLightPose(Minecraft client, boolean lit) {
            RingGeometry geometry = ClientRingState.geometry();
            if (geometry == null || client.player == null) return;
            if (System.nanoTime() < lightCaptureAfterNanos) return;
            // The large star covers the lamp in the radial-up view. Sight the same
            // Atlas cell from a quarter turn away, beyond the live chunk window.
            double distance = geometry.circumferenceBlocks() / 4.0;
            double cameraY = 180.0;
            float pitch = (float)geometry.pitchDegreesToIntrinsic(cameraY + client.player.getEyeHeight(),
                    lightPosition.getY() + 1.0, -distance, 0.0);
            if (!visualEnsurePose(client, "night block light " + lit,
                    lightPosition.getX() + 0.5 + distance, cameraY, lightPosition.getZ() + 0.5,
                    18_000, 90.0F, pitch) || !RingSurfaceTextureRenderer.displayReady()) return;
            if (!visualRequireProfile(client, RingSkyProfile.Backdrop.NIGHT,
                    RingSkyProfile.LightSource.LARGE, "night block light")) return;
            visualCapture(client, lit
                            ? "optional-visual-05-night-large-light-on"
                            : "optional-visual-06-night-large-light-off",
                    lit ? VisualStage.LIGHT_OFF : VisualStage.APPLY_VOID_NONE);
        }

        private void visualApplyVoidNone(Minecraft client) {
            if (client.getConnection() == null) return;
            if (lightPosition != null && client.getSingleplayerServer() != null) {
                var position = lightPosition;
                var server = client.getSingleplayerServer();
                server.execute(() -> server.overworld().setChunkForced(
                        position.getX() >> 4, position.getZ() >> 4, false));
                lightPosition = null;
            }
            RingSkyProfile profile = ClientRingState.skyProfile();
            if (profile.backdrop() == RingSkyProfile.Backdrop.VOID
                    && profile.lightSource() == RingSkyProfile.LightSource.NONE) {
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] live-profile commands=sky-void,sun-none "
                                + "applied=VOID+NONE");
                visualAdvance(VisualStage.VOID_POSE);
                return;
            }
            if (!operationRequested) {
                operationRequested = true;
                client.getConnection().sendCommand("ringworld sky void");
                client.getConnection().sendCommand("ringworld sun none");
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] sent live /ringworld sky void and "
                                + "/ringworld sun none");
            }
        }

        private void visualVoidPose(Minecraft client, boolean reopened) {
            RingGeometry geometry = ClientRingState.geometry();
            if (geometry == null || client.player == null) return;
            double y = 120.0;
            if (!visualEnsurePose(client,
                    reopened ? "reopened Void+None" : "Void+None",
                    geometry.circumferenceBlocks() / 4.0, y, 0.5,
                    18_000, 90.0F, visualTangentPitch(geometry, y))) return;
            if (!visualRequireProfile(client, RingSkyProfile.Backdrop.VOID,
                    RingSkyProfile.LightSource.NONE, "Void+None")) return;
            visualCapture(client, reopened
                            ? "optional-visual-08-reopen-void-none"
                            : "optional-visual-07-void-none",
                    reopened ? VisualStage.FINAL_DISCONNECT
                            : VisualStage.FIRST_DISCONNECT);
        }

        private void visualDisconnect(Minecraft client, boolean finalDisconnect) {
            if (client.level == null || client.getSingleplayerServer() == null) return;
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] requesting normal disconnect final={}",
                    finalDisconnect);
            if (!finalDisconnect) {
                firstStopData = client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve("data/ringworld");
            }
            disconnectCount++;
            ClientWorldLifecycle.disconnect(client, Component.literal(
                    finalDisconnect ? "Optional visual smoke complete"
                            : "Optional visual smoke reopen checkpoint"));
            visualAdvance(finalDisconnect
                    ? VisualStage.WAIT_FINAL_CLEAR : VisualStage.WAIT_FIRST_CLEAR);
        }

        private void visualWaitClear(Minecraft client, boolean finalClear) {
            if (client.level != null || client.getSingleplayerServer() != null
                    || !RingWorldClientSession.isCleared()) {
                if (visualStageTicks <= DISCONNECT_TIMEOUT_TICKS) return;
                visualFail(client, "normal disconnect did not clear the client session");
                return;
            }
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] disconnect-clear ordinal={} "
                            + "clientSession=true renderer=true textures=true",
                    disconnectCount);
            if (finalClear) {
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] PASS captures={} partialCapture={} "
                                + "oneWorld=true reopen=true",
                        screenshotWrites, partialCaptureSaved);
                visualStage = VisualStage.DONE;
                client.stop();
            } else {
                // Preserve both authoritative files before a reopened server can repair missing cells.
                Path snapshot = client.gameDirectory.toPath().resolve("ringworld-first-stop");
                try {
                    Files.createDirectory(snapshot);
                    Files.copy(firstStopData.resolve("settings.dat"), snapshot.resolve("settings.dat"));
                    Files.copy(firstStopData.resolve("terrain-atlas.rwat.gz"), snapshot.resolve("terrain-atlas.rwat.gz"));
                } catch (IOException e) {
                    visualFail(client, "could not retain first stopped Atlas: " + e);
                    return;
                }
                visualAdvance(VisualStage.REOPEN);
            }
        }

        private void visualReopen(Minecraft client) {
            if (client.level != null || client.getSingleplayerServer() != null) return;
            if (!reopenRequested && client.getOverlay() == null) {
                reopenRequested = true;
                reopenRequestedFrame = renderedFrames;
                RingWorldMod.LOGGER.info(
                        "[optional-visual-smoke] reopening same disposable world '{}'",
                        WORLD_NAME);
                ClientWorldLifecycle.openWorld(client, WORLD_NAME,
                        () -> visualFail(client, "same-world reopen was cancelled"));
                visualAdvance(VisualStage.WAIT_REOPEN_READY);
            }
        }

        private void visualWaitReopenReady(Minecraft client) {
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            if (client.player == null || client.level == null || atlas == null
                    || !atlas.isComplete() || renderedFrames <= reopenRequestedFrame) return;
            if (!EXPECTED_GENERATION.equals(ClientRingState.generationSettings())) {
                visualFail(client, "generation settings mismatch: " + ClientRingState.generationSettings());
                return;
            }
            if (!EXPECTED_WALL.equals(ClientRingState.wallStyle())) {
                visualFail(client, "reopen lost the saved custom wall style");
                return;
            }
            RingSkyProfile expected = new RingSkyProfile(
                    RingSkyProfile.Backdrop.VOID,
                    RingSkyProfile.LightSource.NONE,
                    RingSkyProfile.FORMAT_VERSION);
            if (!expected.equals(ClientRingState.skyProfile())) return;
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] reopen-ready completeAtlas=true "
                            + "wallPersisted=true profile=VOID+NONE");
            visualAdvance(VisualStage.REOPEN_POSE);
        }

        private boolean visualEnsurePose(
                Minecraft client, String label,
                double x, double y, double z, int time,
                float yaw, float pitch) {
            RingGeometry geometry = ClientRingState.geometry();
            if (geometry == null || client.player == null) return false;
            boolean atPose = Math.abs(geometry.shortestCircumferenceDelta(
                    x, client.player.getX())) < 1.5
                    && Math.abs(client.player.getY() - y) < 1.5
                    && Math.abs(client.player.getZ() - z) < 1.5;
            if (operationComplete && client.player.getAbilities().mayfly && !client.player.getAbilities().flying) {
                // A grounded client can cancel server-granted flight during the teleport.
                client.player.getAbilities().flying = true;
                client.player.onUpdateAbilities();
            }
            if (!operationRequested || (operationComplete && !atPose && visualStageTicks - lastPoseRequestTick >= 40)) {
                if (++poseRequests > 3) {
                    visualFail(client, label + " pose did not settle at " + x + ", " + y + ", " + z
                            + "; observed " + client.player.position());
                    return false;
                }
                lastPoseRequestTick = visualStageTicks;
                captureSettling = false;
                visualRequestServerOperation(client, label + " pose", context -> {
                    RingIntegratedCaptureControl.normalizeEnvironment(context, time, false);
                    RingIntegratedCaptureControl.teleport(context, x, y, z);
                });
                return false;
            }
            if (!operationComplete || !atPose || !client.player.getAbilities().flying) return false;
            client.player.setYRot(yaw);
            client.player.setXRot(pitch);
            RingTerrainAtlas atlas = ClientRingState.terrainAtlas();
            boolean incompleteAtlas = atlas == null || !atlas.isComplete();
            if ((incompleteAtlas && !client.levelRenderer.hasRenderedAllChunks())
                    || RingSurfaceTextureRenderer.legacyProxyDrawnThisFrame() < 0.5F) {
                captureSettling = false;
                return false;
            }
            if (!captureSettling) {
                captureSettling = true;
                visualReadyAfterFrame = renderedFrames + SETTLE_FRAMES;
                return false;
            }
            return renderedFrames >= visualReadyAfterFrame
                    && RingSurfaceTextureRenderer.legacyProxyDrawnThisFrame() >= 0.5F;
        }

        private void visualRequestServerOperation(
                Minecraft client, String label,
                java.util.function.Consumer<RingIntegratedCaptureControl.Context> action) {
            operationRequested = true;
            operationComplete = false;
            operationFailure = null;
            RingIntegratedCaptureControl.execute(client, label, action,
                    () -> operationComplete = true,
                    detail -> operationFailure = detail);
        }

        private boolean visualRequireProfile(
                Minecraft client, RingSkyProfile.Backdrop backdrop,
                RingSkyProfile.LightSource light, String label) {
            RingSkyProfile profile = ClientRingState.skyProfile();
            if (profile.backdrop() == backdrop && profile.lightSource() == light) {
                return true;
            }
            visualFail(client, label + " profile mismatch: " + profile);
            return false;
        }

        private float visualTangentPitch(RingGeometry geometry, double cameraY) {
            double distance = RingRenderProfile.create(
                    geometry, PARTIAL_HANDOFF_VIEW_DISTANCE_CHUNKS * 16.0)
                    .effectiveViewDistanceBlocks();
            return (float)geometry.pitchDegreesToIntrinsic(
                    cameraY, ClientRingState.surfaceReferenceY(), distance, 0.0);
        }

        private void visualCapture(
                Minecraft client, String name, VisualStage next) {
            screenshotRequests++;
            afterScreenshot = next;
            Screenshot.grab(client.gameDirectory, name + ".png",
                    client.getMainRenderTarget(), 1, message -> {
                        screenshotWrites++;
                        RingWorldMod.LOGGER.info(
                                "[optional-visual-smoke] screenshot {}: {}",
                                name, message.getString());
                    });
            visualAdvance(VisualStage.SCREENSHOT_PENDING);
        }

        private void visualWaitScreenshot() {
            if (screenshotWrites >= screenshotRequests) {
                visualAdvance(afterScreenshot);
            }
        }

        private void observePreviewStage() {
            int observed = ClientRingState.terrainPreviewStage();
            if (observed < 0 || observed == latestPreviewStage) return;
            latestPreviewStage = observed;
            RingWorldMod.LOGGER.info(
                    "[optional-visual-smoke] preview-transition stage={} wire={}",
                    previewLabel(observed), observed);
        }

        private String previewLabel(int wireValue) {
            return wireValue < 0 ? "none"
                    : RingTerrainPreviewStage.fromWireValue(wireValue).logLabel();
        }

        private void visualAdvance(VisualStage next) {
            visualStage = next;
            visualStageTicks = 0;
            poseRequests = 0;
            lastPoseRequestTick = 0;
            operationRequested = false;
            operationComplete = false;
            operationFailure = null;
            captureSettling = false;
            visualReadyAfterFrame = renderedFrames;
        }

        private boolean visualFail(Minecraft client, String reason) {
            if (visualStage == VisualStage.DONE) return true;
            RingWorldMod.LOGGER.error(
                    "[optional-visual-smoke] FAIL stage={} reason={}",
                    visualStage, reason);
            visualStage = VisualStage.DONE;
            client.stop();
            return true;
        }

        private enum VisualStage {
            WAIT_READY,
            WAIT_PREVIEW,
            WAIT_PARTIAL_PAUSE,
            PARTIAL_POSE,
            WAIT_COMPLETE,
            COMPLETE_TERRAIN_POSE,
            LOW_SAVED_VIEW,
            LOW_SHORE_VIEW,
            RESTORE_VIEW,
            WALL_INNER_POSE,
            WALL_OUTER_POSE,
            APPLY_NIGHT_LARGE,
            LIGHT_ON,
            LIGHT_ON_POSE,
            LIGHT_OFF,
            LIGHT_OFF_POSE,
            APPLY_VOID_NONE,
            VOID_POSE,
            SCREENSHOT_PENDING,
            FIRST_DISCONNECT,
            WAIT_FIRST_CLEAR,
            REOPEN,
            WAIT_REOPEN_READY,
            REOPEN_POSE,
            FINAL_DISCONNECT,
            WAIT_FINAL_CLEAR,
            DONE
        }
    }
}
