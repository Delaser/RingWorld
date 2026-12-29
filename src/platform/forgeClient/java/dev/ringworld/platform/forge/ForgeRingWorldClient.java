package dev.ringworld.platform.forge;

import com.mojang.brigadier.arguments.FloatArgumentType;
import dev.ringworld.RingWorldMod;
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
import dev.ringworld.client.RingAtlasHudRenderer;
import net.minecraftforge.client.event.RenderGuiEvent;
import dev.ringworld.client.RingProjectionCaptureClient;
import dev.ringworld.client.RingVisualParityCaptureClient;
import dev.ringworld.client.RingWorldClientSession;
import dev.ringworld.client.RingWorldCreationUiTestClient;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.ringworld.client.RingClientPlay;
import dev.ringworld.client.compat.DhAtlasSupport;
import dev.ringworld.net.RingPayload;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.NetworkDirection;
import java.util.function.BiConsumer;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Forge 47 client lifecycle, payload handlers, and cache/network adapters. */
@EventBusSubscriber(modid = RingWorldMod.MOD_ID, value = Dist.CLIENT)
public final class ForgeRingWorldClient {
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

    private ForgeRingWorldClient() { }

    public static void register(IEventBus modEventBus) {
        dev.ringworld.client.menu.OrbitalMenu.initialize(FMLPaths.CONFIGDIR.get(),
                dev.ringworld.world.RingWorldConfig.load().testMode());
        ClientRingState.configureCacheDirectory(FMLPaths.GAMEDIR.get().resolve("ringworld-cache"));
        RingClientPayloadTransport.configure(new ForgePayloadTransport());
        RingClientPlay.register(ForgeRingWorldClient::registerReceiver, RingWorldClientSession::clear);
        DhAtlasSupport.initialize(ModList.get().isLoaded("distanthorizons"));
        modEventBus.addListener(ForgeRingWorldClient::registerShaders);
        RingWorldMod.LOGGER.info("RingWorld Forge 47 client bootstrap active");
    }

    private static <T extends RingPayload> void registerReceiver(RingPayload.Type<T> type, BiConsumer<T, Minecraft> handler) {
        ForgePlayChannels.INSTANCE.registerClient(type, (payload, connection) -> {
            var client = Minecraft.getInstance();
            if (client.getConnection() != null && client.getConnection().getConnection() == connection) {
                handler.accept(payload, client);
            }
        });
    }

    private static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(
                            event.getResourceProvider(),
                            "ringworld:ring_surface",
                            DefaultVertexFormat.POSITION_TEX_COLOR),
                    dev.ringworld.client.render.RingSurfaceTextureRenderer::installShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                            "ringworld:ring_clouds", DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
                    dev.ringworld.client.render.RingCloudShaderState::installShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                            "ringworld:ring_star", DefaultVertexFormat.POSITION_TEX),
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

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft client = Minecraft.getInstance();
        dev.ringworld.client.RingAtlasPerformanceFeedback.tick(client);
        dev.ringworld.client.RingDistortionTuning.tick(client);
        dev.ringworld.client.render.RingProjectionGpuProbe.tick(client);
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
    public static void onRenderGui(RenderGuiEvent.Post event) {
        RingAtlasHudRenderer.render(event.getGuiGraphics(), Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        PROJECTION_CAPTURE.frameRendered();
        HANDOFF_FOLIAGE_CAPTURE.frameRendered();
        VISUAL_PARITY_CAPTURE.frameRendered();
        ATLAS_PREGENERATION_UI_TEST.frameRendered();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RingWorldClientSession.clear();
    }

    private static final class ForgePayloadTransport implements RingClientPayloadTransport.Adapter {
        @Override
        public boolean canSend(RingPayload.Type<?> type) {
            var connection = Minecraft.getInstance().getConnection();
            return connection != null && ForgePlayChannels.INSTANCE.canSend(connection.getConnection(), type);
        }

        @Override
        public void send(RingPayload payload) {
            var connection = Minecraft.getInstance().getConnection();
            if (connection != null) ForgePlayChannels.send(connection.getConnection(), NetworkDirection.PLAY_TO_SERVER, payload);
        }
    }
}
