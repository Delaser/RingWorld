package dev.ringworld.platform.neoforge;

import com.mojang.brigadier.arguments.FloatArgumentType;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.AtlasPregenerationClientState;
import dev.ringworld.client.AtlasPregenerationUiTestClient;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.CurvedObjectCaptureClient;
import dev.ringworld.client.LayoutSwitchTestClient;
import dev.ringworld.client.MultiplayerTestClient;
import dev.ringworld.client.ProductionLifecycleTestClient;
import dev.ringworld.client.RingClientPayloadTransport;
import dev.ringworld.client.RingClientCommandRouting;
import dev.ringworld.client.RingHandoffFoliageCaptureClient;
import dev.ringworld.client.RingMapCompassCaptureClient;
import dev.ringworld.client.RingAtlasLightCommand;
import dev.ringworld.client.RingProjectionCaptureClient;
import dev.ringworld.client.RingVisualParityCaptureClient;
import dev.ringworld.client.RingWorldClientSession;
import dev.ringworld.client.RingWorldCreationUiTestClient;
import dev.ringworld.net.RingAtlasPregenerationStatusPayload;
import dev.ringworld.net.RingSettingsHandshake;
import dev.ringworld.net.RingSettingsPayload;
import dev.ringworld.net.RingSkyProfilePayload;
import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainAtlasRequestPayload;
import dev.ringworld.net.RingTerrainAtlasRevisionPayload;
import dev.ringworld.net.RingTerrainAtlasTilePayload;
import dev.ringworld.net.RingTerrainPreviewPayload;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientDiagnostics;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610BearingFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610KineticNetworkFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610LinearContraptionFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610KineticVisualFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610WindmillFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrainGraphClientFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrainGameplayFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrainCurveClientFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrainInfrastructureClientFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrainTargetingClientFixture;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingWorldSettings;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** NeoForge client lifecycle, payload handlers, and cache/network adapters. */
@EventBusSubscriber(modid = RingWorldMod.MOD_ID, value = Dist.CLIENT)
public final class NeoForgeRingWorldClient {
    private static final ProductionLifecycleTestClient PRODUCTION_LIFECYCLE =
            new ProductionLifecycleTestClient();
    private static final LayoutSwitchTestClient LAYOUT_SWITCH = new LayoutSwitchTestClient();
    private static final MultiplayerTestClient MULTIPLAYER_TEST = new MultiplayerTestClient();
    private static final RingProjectionCaptureClient PROJECTION_CAPTURE =
            new RingProjectionCaptureClient();
    private static final RingHandoffFoliageCaptureClient HANDOFF_FOLIAGE_CAPTURE =
            new RingHandoffFoliageCaptureClient();
    private static final RingVisualParityCaptureClient VISUAL_PARITY_CAPTURE =
            new RingVisualParityCaptureClient();
    private static final CurvedObjectCaptureClient CURVED_OBJECT_CAPTURE =
            new CurvedObjectCaptureClient();
    private static final AtlasPregenerationUiTestClient ATLAS_PREGENERATION_UI_TEST =
            new AtlasPregenerationUiTestClient();
    private static final RingWorldCreationUiTestClient CREATION_UI_TEST =
            new RingWorldCreationUiTestClient();
    private static final RingMapCompassCaptureClient MAP_COMPASS_CAPTURE =
            new RingMapCompassCaptureClient();

    private NeoForgeRingWorldClient() { }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            RingCreate610ClientDiagnostics.recordEntityLeave(event.getEntity().getId());
        }
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) ->
                event.enqueueWork(() -> dev.ringworld.client.compat.DhAtlasSupport.initialize(
                        net.neoforged.fml.ModList.get().isLoaded("distanthorizons"))));
        dev.ringworld.client.menu.OrbitalMenu.initialize(FMLPaths.CONFIGDIR.get(),
                dev.ringworld.world.RingWorldConfig.load().testMode());
        ClientRingState.configureCacheDirectory(FMLPaths.GAMEDIR.get().resolve("ringworld-cache"));
        RingClientPayloadTransport.configure(new NeoForgePayloadTransport());
        NeoForgeRingWorldNetworking.configureClientPayloadHandler(
                NeoForgeRingWorldClient::handleClientPayload);
        modEventBus.addListener(NeoForgeRingWorldClient::registerShaders);
        RingWorldMod.LOGGER.info("RingWorld NeoForge client bootstrap active");
    }

    private static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(
                            event.getResourceProvider(),
                            ResourceLocation.fromNamespaceAndPath("ringworld", "ring_surface"),
                            DefaultVertexFormat.POSITION_TEX_COLOR),
                    dev.ringworld.client.render.RingSurfaceTextureRenderer::installShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                            ResourceLocation.fromNamespaceAndPath("ringworld", "ring_star"),
                            DefaultVertexFormat.POSITION_TEX),
                    dev.ringworld.client.render.RingSurfaceTextureRenderer::installStarShader);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not load the RingWorld surface shader", failure);
        }
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ringworld").then(
            dev.ringworld.world.RingLodCommandSuggestions.shaderSupport(
                context -> {
                    String message = dev.ringworld.client.RingShaderSupport.summary();
                    context.getSource().sendSuccess(() -> Component.literal(message), false);
                    return 1;
                },
                context -> {
                    String message = dev.ringworld.client.RingShaderSupport.select(true);
                    context.getSource().sendSuccess(() -> Component.literal(message), false);
                    return 1;
                },
                context -> {
                    String message = dev.ringworld.client.RingShaderSupport.select(false);
                    context.getSource().sendSuccess(() -> Component.literal(message), false);
                    return 1;
                })));
        event.getDispatcher().register(Commands.literal("ringworld").then(
            dev.ringworld.world.RingLodCommandSuggestions.atlasContrast((source, value) -> {
                String message = dev.ringworld.client.RingAtlasContrast.command(value);
                source.sendSuccess(() -> Component.literal(message), false);
                return 1;
            })));
        var lod = Commands.literal("lod").executes(context -> {
            String message = dev.ringworld.client.RingClientLodTuning.summary();
            context.getSource().sendSuccess(() -> Component.literal(message), false);
            return 1;
        });
        lod.then(dev.ringworld.world.RingLodCommandSuggestions.band(context -> {
            String message = dev.ringworld.client.RingClientLodTuning.band(null);
            context.getSource().sendSuccess(() -> Component.literal(message), false);
            return 1;
        }, context -> {
            String message = dev.ringworld.client.RingClientLodTuning.band(FloatArgumentType.getFloat(context, "width"));
            context.getSource().sendSuccess(() -> Component.literal(message), false);
            return 1;
        }));
        lod.then(Commands.literal("show").executes(context -> {
            String message = dev.ringworld.client.RingClientLodTuning.summary();
            context.getSource().sendSuccess(() -> Component.literal(message), false);
            return 1;
        }));
        lod.then(Commands.literal("reset").executes(context -> {
            String message = dev.ringworld.client.RingClientLodTuning.select(null);
            context.getSource().sendSuccess(() -> Component.literal(message), false);
            return 1;
        }));
        for (var quality : dev.ringworld.world.RingLodQuality.values()) {
            lod.then(Commands.literal(quality.command()).executes(context -> {
                String message = dev.ringworld.client.RingClientLodTuning.select(quality);
                context.getSource().sendSuccess(() -> Component.literal(message), false);
                return 1;
            }));
        }
        event.getDispatcher().register(RingClientCommandRouting.withDistortion(
                    Commands.literal("ringworld").then(lod),
                    (source, message) -> source.sendSuccess(() -> Component.literal(message), false)));
        var falloff = Commands.argument("falloff", FloatArgumentType.floatArg(
                dev.ringworld.world.RingAtlasLightProfile.MIN_FALLOFF,
                dev.ringworld.world.RingAtlasLightProfile.MAX_FALLOFF));
        falloff.then(Commands.argument("peak", FloatArgumentType.floatArg(
                        dev.ringworld.world.RingAtlasLightProfile.MIN_PEAK,
                        dev.ringworld.world.RingAtlasLightProfile.MAX_PEAK))
                .executes(context -> applyAtlasLightResult(
                        context.getSource(), RingAtlasLightCommand.tune(
                                FloatArgumentType.getFloat(context, "falloff"),
                                FloatArgumentType.getFloat(context, "peak")))));
        var ringLights = Commands.literal("ringlights")
                .executes(context -> applyAtlasLightResult(
                        context.getSource(), RingAtlasLightCommand.show()))
                .then(Commands.literal("show")
                        .executes(context -> applyAtlasLightResult(
                                context.getSource(), RingAtlasLightCommand.show())))
                .then(Commands.literal("reset")
                        .executes(context -> applyAtlasLightResult(
                                context.getSource(), RingAtlasLightCommand.reset())))
                .then(falloff);
        event.getDispatcher().register(RingClientCommandRouting.withServerFallback(
                Commands.literal("ringworld").then(ringLights)));
    }

    private static int applyAtlasLightResult(
            CommandSourceStack source, RingAtlasLightCommand.Result result) {
        Component feedback = Component.literal(result.message());
        if (result.success()) source.sendSuccess(() -> feedback, false);
        else source.sendFailure(feedback);
        return result.success() ? 1 : 0;
    }

    private static void handleClientPayload(CustomPacketPayload payload, IPayloadContext context) {
        if (payload instanceof RingSettingsPayload settings) handleSettings(settings, context);
        else if (payload instanceof dev.ringworld.net.RingBuildingSettingsPayload building)
            handleBuildingSettings(building, context);
        else if (payload instanceof RingSkyProfilePayload sky) handleSkyProfile(sky, context);
        else if (payload instanceof RingTerrainAtlasMetadataPayload metadata) handleAtlasMetadata(metadata, context);
        else if (payload instanceof dev.ringworld.net.RingAtlasResumeResult resume)
            context.enqueueWork(() -> ClientRingState.applyAtlasResume(resume));
        else if (payload instanceof dev.ringworld.net.RingAtlasBatchPayload batch)
            context.enqueueWork(() -> ClientRingState.applyAtlasBatch(batch));
        else if (payload instanceof dev.ringworld.net.RingUltraPayload ultra)
            context.enqueueWork(() -> dev.ringworld.client.render.RingUltraClient.receive(ultra));
        else if (payload instanceof RingTerrainAtlasTilePayload tile) handleAtlasTile(tile, context);
        else if (payload instanceof RingTerrainAtlasRevisionPayload revision) handleAtlasRevision(revision, context);
        else if (payload instanceof RingTerrainPreviewPayload preview) handleTerrainPreview(preview, context);
        else if (payload instanceof RingAtlasPregenerationStatusPayload status) handleAtlasStatus(status, context);
        else context.disconnect(Component.literal("Unknown RingWorld client payload."));
    }

    private static void handleBuildingSettings(dev.ringworld.net.RingBuildingSettingsPayload payload,
                                               IPayloadContext context) {
        context.enqueueWork(() -> ClientRingState.setBuildingSettings(payload));
    }

    private static void handleSettings(RingSettingsPayload payload, IPayloadContext context) {
        // Keep session teardown, static client state, and acknowledgement send
        // together on the client game thread. enqueueWork is immediate when the
        // client payload registry has already selected that thread.
        context.enqueueWork(() -> handleSettingsOnClientThread(payload, context));
    }

    private static void handleSettingsOnClientThread(
            RingSettingsPayload payload, IPayloadContext context) {
        if (payload.formatVersion() != RingWorldSettings.FORMAT_VERSION) {
            context.disconnect(Component.literal(
                    "Incompatible RingWorld format: server=" + payload.formatVersion()
                            + ", client=" + RingWorldSettings.FORMAT_VERSION));
            return;
        }
        if (!RingSettingsHandshake.hasMatchingPayloadFingerprint(payload)) {
            context.disconnect(Component.literal("RingWorld layout fingerprint mismatch."));
            return;
        }
        if (!requiredServerChannelsAvailable()) {
            context.disconnect(Component.literal(
                    "Server RingWorld feature channels are missing or out of date."));
            return;
        }
        RingWorldClientSession.clear();
        long fingerprint = RingSettingsHandshake.fingerprintFor(payload);
        ClientRingState.set(new RingGeometry(payload.width(), payload.circumference()),
                payload.wallHeight(), payload.surfaceReferenceY(),
                payload.terrainNoiseMapping(), payload.wallStyle(), payload.skyProfile(),
                payload.generationSettings(), payload.seed(), payload.formatVersion(), fingerprint);
        ClientRingState.configureNether(payload.torus());
        RingClientPayloadTransport.send(RingSettingsHandshake.acknowledgementFor(payload));
    }

    private static void handleSkyProfile(
            RingSkyProfilePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            try {
                ClientRingState.setSkyProfile(payload.profile());
            } catch (IllegalArgumentException exception) {
                context.disconnect(Component.literal("Invalid RingWorld sky profile from server."));
            }
        });
    }

    private static boolean requiredServerChannelsAvailable() {
        return RingClientPayloadTransport.canSend(dev.ringworld.net.RingBuildingControlPayload.ID)
                && RingClientPayloadTransport.canSend(dev.ringworld.net.RingSettingsAckPayload.ID)
                && RingClientPayloadTransport.canSend(RingTerrainAtlasRequestPayload.ID)
                && RingClientPayloadTransport.canSend(
                        dev.ringworld.net.RingAtlasPregenerationStatusRequestPayload.ID)
                && RingClientPayloadTransport.canSend(
                        dev.ringworld.net.RingAtlasPregenerationControlPayload.ID);
    }

    private static void handleAtlasMetadata(
            RingTerrainAtlasMetadataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> handleAtlasMetadataOnClientThread(payload, context));
    }

    private static void handleAtlasMetadataOnClientThread(
            RingTerrainAtlasMetadataPayload payload, IPayloadContext context) {
        ClientRingState.installTerrainAtlas(payload, cacheComplete -> {
            if (Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)) return;
            if (!RingClientPayloadTransport.canSend(RingTerrainAtlasRequestPayload.ID)) {
                context.disconnect(Component.literal(
                        "Server RingWorld terrain-atlas protocol is missing or out of date."));
                return;
            }
            RingClientPayloadTransport.send(new RingTerrainAtlasRequestPayload(
                    payload.worldHash(), ClientRingState.terrainAtlasDurableRevision(), cacheComplete,
                    ClientRingState.terrainAtlas().contentFingerprint()));
        });
    }

    private static void handleAtlasTile(RingTerrainAtlasTilePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> handleAtlasTileOnClientThread(payload));
    }

    private static void handleAtlasTileOnClientThread(RingTerrainAtlasTilePayload payload) {
        ClientRingState.applyTerrainAtlasTile(
                payload.worldHash(), payload.tileX(), payload.tileZ(), payload.data());
    }

    private static void handleAtlasRevision(
            RingTerrainAtlasRevisionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> handleAtlasRevisionOnClientThread(payload));
    }

    private static void handleAtlasRevisionOnClientThread(RingTerrainAtlasRevisionPayload payload) {
        ClientRingState.commitTerrainAtlasRevision(payload.worldHash(), payload.revision());
    }

    private static void handleTerrainPreview(
            RingTerrainPreviewPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientRingState.installTerrainPreview(payload));
    }

    private static void handleAtlasStatus(
            RingAtlasPregenerationStatusPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> handleAtlasStatusOnClientThread(payload));
    }

    private static void handleAtlasStatusOnClientThread(RingAtlasPregenerationStatusPayload payload) {
        AtlasPregenerationClientState.install(Minecraft.getInstance(), payload);
    }

    @SubscribeEvent
    public static void onTrainFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if (Boolean.getBoolean(RingCreate610TrainGameplayFixture.ENABLE_PROPERTY))
            RingCreate610TrainGameplayFixture.instance().afterRender(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        dev.ringworld.client.RingAtlasPerformanceFeedback.tick(client);
        dev.ringworld.client.RingDistortionTuning.tick(client);
        dev.ringworld.client.render.RingProjectionGpuProbe.tick(client);
        if (Boolean.getBoolean(RingCreate610TrainTargetingClientFixture.ENABLE_PROPERTY)) {
            if (RingCreate610TrainTargetingClientFixture.instance()
                    .startWorldIfEnabled(client)) return;
            RingCreate610TrainTargetingClientFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610TrainInfrastructureClientFixture.ENABLE_PROPERTY)) {
            if (RingCreate610TrainInfrastructureClientFixture.instance()
                    .startWorldIfEnabled(client)) return;
            RingCreate610TrainInfrastructureClientFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610TrainCurveClientFixture.ENABLE_PROPERTY)) {
            if (RingCreate610TrainCurveClientFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610TrainCurveClientFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610TrainGameplayFixture.ENABLE_PROPERTY)) {
            if (RingCreate610TrainGameplayFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610TrainGameplayFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610TrainGraphClientFixture.ENABLE_PROPERTY)) {
            if (RingCreate610TrainGraphClientFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610TrainGraphClientFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610KineticNetworkFixture.ENABLE_PROPERTY)) {
            if (RingCreate610KineticNetworkFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610KineticNetworkFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610LinearContraptionFixture.ENABLE_PROPERTY)) {
            if (RingCreate610LinearContraptionFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610LinearContraptionFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610KineticVisualFixture.ENABLE_PROPERTY)) {
            if (RingCreate610KineticVisualFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610KineticVisualFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610WindmillFixture.ENABLE_PROPERTY)) {
            if (RingCreate610WindmillFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610WindmillFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610BearingFixture.ENABLE_PROPERTY)) {
            if (RingCreate610BearingFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610BearingFixture.instance().tick(client);
            return;
        }
        if (Boolean.getBoolean(RingCreate610ClientFixture.ENABLE_PROPERTY)) {
            if (RingCreate610ClientFixture.instance().startWorldIfEnabled(client)) return;
            RingCreate610ClientFixture.instance().tick(client);
            return;
        }
        if (CREATION_UI_TEST.startMenuIfEnabled(client)) {
            CREATION_UI_TEST.tick(client);
            return;
        }
        if (CURVED_OBJECT_CAPTURE.startWorldIfEnabled(client)) return;
        if (MAP_COMPASS_CAPTURE.startWorldIfEnabled(client)) return;
        if (ATLAS_PREGENERATION_UI_TEST.startWorldIfEnabled(client)) return;
        if (client.player != null) ClientRingState.updateCameraPosition(client.player.getX());
        if (!Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)) {
            ClientRingState.saveTerrainAtlasIfDue(false);
        }
        if (dev.ringworld.client.RingUnderwaterCaptureClient.tickIfEnabled(client)) return;
        if (dev.ringworld.client.RingAtlasCacheIdentityTestClient.tickIfEnabled(client)) return;
        if (dev.ringworld.client.RingHorizonCaptureClient.tickIfEnabled(client)) return;
        if (dev.ringworld.client.RingFloatingAtlasCaptureClient.tickIfEnabled(client)) return;
        if (dev.ringworld.client.RingFloatingStructureCaptureClient.tickIfEnabled(client)) return;
        if (PRODUCTION_LIFECYCLE.tick(client)) return;
        if (LAYOUT_SWITCH.tick(client)) return;
        if (MULTIPLAYER_TEST.tick(client)) return;
        if (PROJECTION_CAPTURE.tick(client)) return;
        if (HANDOFF_FOLIAGE_CAPTURE.tick(client)) return;
        if (VISUAL_PARITY_CAPTURE.tick(client)) return;
        if (CURVED_OBJECT_CAPTURE.tick(client)) return;
        if (MAP_COMPASS_CAPTURE.tick(client)) return;
        ATLAS_PREGENERATION_UI_TEST.tick(client);
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (Boolean.getBoolean(RingCreate610KineticNetworkFixture.ENABLE_PROPERTY)) {
            RingCreate610KineticNetworkFixture.instance().frameRendered();
        }
        if (Boolean.getBoolean(RingCreate610LinearContraptionFixture.ENABLE_PROPERTY)) {
            RingCreate610LinearContraptionFixture.instance().frameRendered();
        }
        if (Boolean.getBoolean(RingCreate610BearingFixture.ENABLE_PROPERTY)) {
            RingCreate610BearingFixture.instance().frameRendered();
        }
        if (Boolean.getBoolean(RingCreate610ClientFixture.ENABLE_PROPERTY)) {
            RingCreate610ClientFixture.instance().frameRendered();
        }
        PROJECTION_CAPTURE.frameRendered();
        HANDOFF_FOLIAGE_CAPTURE.frameRendered();
        VISUAL_PARITY_CAPTURE.frameRendered();
        ATLAS_PREGENERATION_UI_TEST.frameRendered();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RingWorldClientSession.clear();
    }

    private static final class NeoForgePayloadTransport implements RingClientPayloadTransport.Adapter {
        @Override
        public boolean canSend(CustomPacketPayload.Type<?> type) {
            var connection = Minecraft.getInstance().getConnection();
            return connection != null && NetworkRegistry.hasChannel(connection, type.id());
        }

        @Override
        public void send(CustomPacketPayload payload) {
            PacketDistributor.sendToServer(payload);
        }
    }
}
