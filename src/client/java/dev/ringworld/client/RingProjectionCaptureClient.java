package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingRenderProfile;
import dev.ringworld.world.RingTerrainAtlas;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Opt-in, non-destructive visual probe for the projection directions and
 * live/proxy handoff that expose complete-ring regressions on large layouts.
 */
public final class RingProjectionCaptureClient {
    private static final String ENABLE_PROPERTY = "ringworld.captureRingProjection";
    private static final String WORLD_PROPERTY = "ringworld.projectionWorld";
    private static final String VIEW_DISTANCE_PROPERTY =
            "ringworld.projectionViewDistanceChunks";
    private static final String ENVIRONMENT_PROPERTY =
            "ringworld.projectionEnvironment";
    private static final int DEFAULT_VIEW_DISTANCE_CHUNKS = 16;
    private static final int MIN_VIEW_DISTANCE_CHUNKS = 2;
    private static final int MAX_VIEW_DISTANCE_CHUNKS = 32;
    private static final int WORLD_OPEN_TIMEOUT_TICKS = 2_400;
    private static final int POSITION_TIMEOUT_TICKS = 600;
    private static final int RENDER_TIMEOUT_TICKS = 1_200;
    private static final double CAPTURE_CAMERA_Y = 120.0;
    private int stage;
    private int environmentIndex;
    private final RingIntegratedCaptureControl.PlayerSafety playerSafety =
            new RingIntegratedCaptureControl.PlayerSafety();
    private final AtomicInteger pendingScreenshots = new AtomicInteger();
    private final boolean allEnvironments = "all".equalsIgnoreCase(
            System.getProperty(ENVIRONMENT_PROPERTY, "noon").trim());
    private int settleTicks;
    private int atlasWaitTicks;
    private boolean waitingLogged;
    private int worldOpenTicks;
    private boolean worldOpenRequested;
    private boolean worldReadyLogged;
    private final CopiedWorldFileFixUpgrade copiedWorldFileFixUpgrade =
            new CopiedWorldFileFixUpgrade();
    private int completionTicks;
    private boolean focusPolicyApplied;
    private boolean captureSetupRequested;
    private volatile boolean captureSetupComplete;
    private volatile String captureSetupFailure;
    private int capturePoseWaitTicks;
    private int renderReadyWaitTicks;
    private CaptureEnvironment selectedEnvironment;
    private boolean captureStageArmed;
    private float capturePitch;
    private long lastFrameNanos;
    private long totalFrameNanos;
    private long maxFrameNanos;
    private int frameSamples;
    private int slowFrames;

    public boolean tick(Minecraft client) {
        if (!Boolean.getBoolean(ENABLE_PROPERTY)) return false;
        applyFocusPolicy(client);
        if (stage >= 4) return true;
        if (!ensureWorldOpen(client)) return true;
        if (!playerSafety.ensure(client, detail -> finish(client, false, detail))) return true;
        if (stage == 3) {
            if (++completionTicks > POSITION_TIMEOUT_TICKS) {
                finish(client, false, "timed out saving projection screenshots");
                return true;
            }
            if (completionTicks < 20 || pendingScreenshots.get() != 0) return true;
            RingWorldMod.LOGGER.info("[projection-capture] environment={} complete", selectedEnvironment().id);
            if (allEnvironments && ++environmentIndex < CaptureEnvironment.values().length) {
                selectedEnvironment = CaptureEnvironment.values()[environmentIndex];
                stage = 0;
                completionTicks = 0;
                captureSetupRequested = false;
                captureSetupComplete = false;
                capturePoseWaitTicks = 0;
                renderReadyWaitTicks = 0;
            } else finish(client, true, "captures complete");
            return true;
        }
        if (RingMinecraftClientAccess.screen(client) instanceof PauseScreen) RingMinecraftClientAccess.setScreen(client, null);
        if (RingMinecraftClientAccess.screen(client) != null) return true;

        RingGeometry geometry = ClientRingState.geometry();
        var atlas = ClientRingState.terrainAtlas();
        if (geometry == null || atlas == null || !atlas.isComplete()
                || !dev.ringworld.client.render.RingSurfaceTextureRenderer.captureReady()) {
            if (!waitingLogged) {
                waitingLogged = true;
                RingWorldMod.LOGGER.info(
                        "[projection-capture] waiting for complete terrain atlas");
            }
            if (++atlasWaitTicks % 600 == 0) {
                RingWorldMod.LOGGER.info(
                        "[projection-capture] atlas progress {}/{} cells",
                        atlas == null ? 0 : atlas.presentCount(),
                        atlas == null ? 0 : atlas.cellCount());
            }
            return true;
        }

        if (!ensureCaptureSetup(client, geometry)) return true;
        int cameraChunkX = client.player.blockPosition().getX() >> 4;
        int cameraChunkZ = client.player.blockPosition().getZ() >> 4;
        // The tangent and handoff poses look west. Check inside the requested
        // range and within the nearest image on small rings.
        int westOffset = Math.min(Math.max(1, client.options.renderDistance().get() - 2),
                (geometry.circumferenceChunks() - 1) / 2);
        var chunks = client.level.getChunkSource();
        if (!chunks.hasChunk(cameraChunkX, cameraChunkZ)
                || !chunks.hasChunk(cameraChunkX - westOffset, cameraChunkZ)
                || !client.levelRenderer.hasRenderedAllSections()) {
            settleTicks = 0;
            if (++renderReadyWaitTicks > RENDER_TIMEOUT_TICKS) {
                finish(client, false, "timed out rendering centered capture pose");
            }
            return true;
        }
        if (!captureStageArmed) {
            armCaptureStage(client, geometry, atlas);
            return true;
        }
        client.player.setYRot(90.0F);
        client.player.setXRot(capturePitch);
        if (++settleTicks < 100) return true;
        settleTicks = 0;

        if (stage == 0) {
            captureScreenshot(client, "tangent");
            RingWorldMod.LOGGER.info(
                    "[projection-capture] tangent/along-ring view captured at C={}, R={}",
                    geometry.circumferenceBlocks(), geometry.radius());
            completeCaptureStage("tangent");
            return true;
        }

        if (stage == 1) {
            captureScreenshot(client, "handoff");
            RingWorldMod.LOGGER.info(
                    "[projection-capture] live/proxy handoff captured at pitch={}",
                    capturePitch);
            completeCaptureStage("handoff");
            return true;
        }

        captureScreenshot(client, "up");
        RingWorldMod.LOGGER.info(
                "[projection-capture] radial/up view captured at C={}, diameter={}; complete",
                geometry.circumferenceBlocks(), geometry.radius() * 2.0);
        completeCaptureStage("radial-up");
        return true;
    }

    public void frameRendered() {
        if (!Boolean.getBoolean(ENABLE_PROPERTY) || !captureStageArmed) return;
        long now = System.nanoTime();
        if (lastFrameNanos != 0L) {
            long elapsed = now - lastFrameNanos;
            totalFrameNanos += elapsed;
            maxFrameNanos = Math.max(maxFrameNanos, elapsed);
            frameSamples++;
            if (elapsed > 50_000_000L) slowFrames++;
        }
        lastFrameNanos = now;
    }

    private boolean ensureWorldOpen(Minecraft client) {
        if (client.player != null && client.level != null) {
            if (!worldReadyLogged) {
                RingWorldMod.LOGGER.info("[projection-capture] world '{}' ready", projectionWorld());
                worldReadyLogged = true;
            }
            return true;
        }
        if (++worldOpenTicks > WORLD_OPEN_TIMEOUT_TICKS) {
            finish(client, false, "timed out opening save '" + projectionWorld()
                    + "' screen=" + CopiedWorldFileFixUpgrade.currentScreen(client));
            return false;
        }
        if (worldOpenRequested && copiedWorldFileFixUpgrade.handleIfRequired(
                client, "projection-capture", projectionWorld())) return false;
        if (!worldOpenRequested && client.isGameLoadFinished()
                && client.getSingleplayerServer() == null) {
            worldOpenRequested = true;
            RingWorldMod.LOGGER.info("[projection-capture] opening copied save '{}' in-process",
                    projectionWorld());
            client.createWorldOpenFlows().openWorld(projectionWorld(),
                    () -> finish(client, false,
                            "save load cancelled for '" + projectionWorld() + "'"));
        }
        return false;
    }

    /**
     * Projection capture is an unattended harness run. Gradle and the desktop
     * can move its window behind another application while atlas work is still
     * server-driven, so do not pause the integrated server merely for losing
     * focus. Keep the same inactive-frame policy as the other test clients.
     */
    private void applyFocusPolicy(Minecraft client) {
        if (focusPolicyApplied) return;
        client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
        client.options.pauseOnLostFocus = false;
        focusPolicyApplied = true;
        RingWorldMod.LOGGER.info("[projection-capture] applied unattended focus policy");
    }

    private boolean ensureCaptureSetup(Minecraft client, RingGeometry geometry) {
        String failure = captureSetupFailure;
        if (failure != null) {
            finish(client, false, failure);
            return false;
        }
        int viewDistance = projectionViewDistanceChunks();
        CaptureEnvironment environment = selectedEnvironment();
        // Copied review worlds can contain old sample structures at the default pose.
        double targetX = Double.parseDouble(System.getProperty(
                "ringworld.projectionCameraX",
                Double.toString(geometry.circumferenceBlocks() / 4.0)));
        if (!Double.isFinite(targetX) || targetX < 0.0
                || targetX >= geometry.circumferenceBlocks()) {
            finish(client, false, "projectionCameraX must be inside the canonical circumference");
            return false;
        }
        double targetZ = 0.5;
        if (!captureSetupRequested) {
            client.options.renderDistance().set(viewDistance);
            client.options.broadcastOptions();
            captureSetupRequested = true;
            RingIntegratedCaptureControl.execute(client, "projection setup",
                    context -> {
                        RingIntegratedCaptureControl.normalizeEnvironment(
                                context, environment.timeTicks, environment.raining);
                        RingIntegratedCaptureControl.teleport(
                                context, targetX, CAPTURE_CAMERA_Y, targetZ);
                    },
                    () -> captureSetupComplete = true,
                    detail -> captureSetupFailure = detail);
            RingWorldMod.LOGGER.info(
                    "[projection-capture] requested integrated-server environment={} and "
                            + "centered pose x={}, y={}, z={} at {} chunks",
                    environment.id, targetX, CAPTURE_CAMERA_Y, targetZ, viewDistance);
            return false;
        }
        if (!captureSetupComplete) return false;
        boolean atPosition = Math.abs(geometry.shortestCircumferenceDelta(
                targetX, client.player.getX())) < 1.5
                && Math.abs(client.player.getY() - CAPTURE_CAMERA_Y) < 1.5
                && Math.abs(client.player.getZ() - targetZ) < 1.5;
        if (!atPosition && ++capturePoseWaitTicks > POSITION_TIMEOUT_TICKS) {
            finish(client, false, "timed out reaching centered capture pose");
        }
        return atPosition;
    }

    record HandoffTarget(double height, float pitch) {}

    /** Both capture drivers face west (yaw 90). Aim from eye level using the active projection. */
    static HandoffTarget westHandoff(Minecraft client, RingTerrainAtlas atlas, double distance) {
        var eye = client.player.getEyePosition();
        double height = atlas.sample(eye.x - distance, eye.z).height();
        var local = RingDistortionTuning.object(atlas.geometry(), eye,
                -distance, height - eye.y, 0.0).cameraLocalPosition();
        return new HandoffTarget(height, (float)-Math.toDegrees(Math.atan2(local.y, Math.hypot(local.x, local.z))));
    }

    private void armCaptureStage(Minecraft client, RingGeometry geometry,
                                 RingTerrainAtlas atlas) {
        if (stage == 0) {
            capturePitch = 0.0F;
            RingWorldMod.LOGGER.info("[projection-capture] tangent capture armed");
        } else if (stage == 1) {
            RingRenderProfile profile = RingClientLodTuning.profile(geometry, projectionViewDistanceChunks() * 16.0);
            double targetDistance = profile.effectiveViewDistanceBlocks();
            var target = RingProjectionCaptureClient.westHandoff(client, atlas, targetDistance);
            double targetHeight = target.height();
            capturePitch = target.pitch();
            RingWorldMod.LOGGER.info(
                    "[projection-capture] {}-chunk handoff capture armed at pitch={}, distance={}, surfaceY={}",
                    projectionViewDistanceChunks(), capturePitch,
                    targetDistance, targetHeight);
        } else {
            capturePitch = -90.0F;
            RingWorldMod.LOGGER.info("[projection-capture] radial-up capture armed");
        }
        resetFrameMetrics();
        captureStageArmed = true;
    }

    private void completeCaptureStage(String label) {
        double averageMillis = frameSamples == 0
                ? 0.0 : totalFrameNanos / 1_000_000.0 / frameSamples;
        RingWorldMod.LOGGER.info(
                "[projection-capture] environment={} {} frame metrics: samples={}, average={} ms, max={} ms, over50ms={}",
                selectedEnvironment().id, label, frameSamples, averageMillis,
                maxFrameNanos / 1_000_000.0, slowFrames);
        stage++;
        captureStageArmed = false;
    }

    private void captureScreenshot(Minecraft client, String view) {
        pendingScreenshots.incrementAndGet();
        RingMinecraftClientAccess.grabScreenshot(
                client.gameDirectory, screenshotName(view),
                RingMinecraftClientAccess.mainRenderTarget(client), 1,
                message -> {
                    RingWorldMod.LOGGER.info("[projection-capture] screenshot: {}", message.getString());
                    pendingScreenshots.decrementAndGet();
                });
    }

    private void resetFrameMetrics() {
        lastFrameNanos = 0L;
        totalFrameNanos = 0L;
        maxFrameNanos = 0L;
        frameSamples = 0;
        slowFrames = 0;
    }

    private int projectionViewDistanceChunks() {
        String configured = System.getProperty(VIEW_DISTANCE_PROPERTY,
                Integer.toString(DEFAULT_VIEW_DISTANCE_CHUNKS)).trim();
        try {
            return Math.clamp(Integer.parseInt(configured),
                    MIN_VIEW_DISTANCE_CHUNKS, MAX_VIEW_DISTANCE_CHUNKS);
        } catch (NumberFormatException exception) {
            RingWorldMod.LOGGER.warn(
                    "[projection-capture] invalid {}='{}'; using {} chunks",
                    VIEW_DISTANCE_PROPERTY, configured, DEFAULT_VIEW_DISTANCE_CHUNKS);
            return DEFAULT_VIEW_DISTANCE_CHUNKS;
        }
    }

    private CaptureEnvironment selectedEnvironment() {
        if (selectedEnvironment != null) return selectedEnvironment;
        if (allEnvironments) return selectedEnvironment = CaptureEnvironment.values()[environmentIndex];
        String configured = System.getProperty(
                ENVIRONMENT_PROPERTY, CaptureEnvironment.NOON.id).trim();
        for (CaptureEnvironment candidate : CaptureEnvironment.values()) {
            if (candidate.id.equalsIgnoreCase(configured)) {
                selectedEnvironment = candidate;
                return candidate;
            }
        }
        RingWorldMod.LOGGER.warn(
                "[projection-capture] invalid {}='{}'; using {}",
                ENVIRONMENT_PROPERTY, configured, CaptureEnvironment.NOON.id);
        selectedEnvironment = CaptureEnvironment.NOON;
        return selectedEnvironment;
    }

    private String screenshotName(String view) {
        CaptureEnvironment environment = selectedEnvironment();
        String environmentPart = environment == CaptureEnvironment.NOON
                ? "" : environment.id + "-";
        return "ringworld-projection-" + environmentPart + view + ".png";
    }

    private String projectionWorld() {
        return System.getProperty(WORLD_PROPERTY, "").trim();
    }

    private void finish(Minecraft client, boolean passed, String detail) {
        if (stage >= 4) return;
        stage = 4;
        RingWorldMod.LOGGER.info("[projection-capture] result={}, {}", passed, detail);
        client.stop();
    }

    private enum CaptureEnvironment {
        NOON("noon", 6_000, false),
        DUSK("dusk", 12_000, false),
        NIGHT("night", 18_000, false),
        RAIN("rain", 6_000, true);

        private final String id;
        private final int timeTicks;
        private final boolean raining;

        CaptureEnvironment(String id, int timeTicks, boolean raining) {
            this.id = id;
            this.timeTicks = timeTicks;
            this.raining = raining;
        }
    }
}
