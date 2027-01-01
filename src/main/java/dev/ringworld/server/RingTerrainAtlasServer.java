package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.net.RingAtlasPregenerationStatusPayload;
import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainAtlasRevisionPayload;
import dev.ringworld.net.RingTerrainAtlasTilePayload;
import dev.ringworld.net.RingAtlasBatchPayload;
import dev.ringworld.net.RingAtlasBatchReceipt;
import dev.ringworld.net.RingAtlasResumePayload;
import dev.ringworld.net.RingAtlasResumeResult;
import dev.ringworld.world.RingAtlasResume;
import dev.ringworld.world.RingAtlasBatch;
import dev.ringworld.net.RingTerrainPreviewPayload;
import dev.ringworld.net.RingSkyProfilePayload;
import dev.ringworld.world.AtlasPregenerationAccess;
import dev.ringworld.world.AtlasPregenerationAction;
import dev.ringworld.world.AtlasPregenerationHandle;
import dev.ringworld.world.AtlasPregenerationOptions;
import dev.ringworld.world.AtlasPregenerationProgress;
import dev.ringworld.world.AtlasPregenerationState;
import dev.ringworld.world.AtlasPregenerationStatus;
import dev.ringworld.world.RingAtlasPregenerationCursor;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingTerrainPreviewStage;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingSkySettings;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import dev.ringworld.net.RingPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

/** Loader-neutral command and streaming coordinator for the authoritative atlas service. */
public final class RingTerrainAtlasServer {
    /** Release background leases before vanilla begins its native chunk drain. */
    public static void serverStopping(net.minecraft.server.MinecraftServer server) {
        for (ServerLevel world : server.getAllLevels()) {
            if (world != null && RingWorldServer.isOverworld(world))
                RingAtlasPregenerationService.interruptForServerStop(world);
        }
    }
    static final int STREAM_TILES_PER_TICK = 8;
    private static final int PROGRESS_INTERVAL_TICKS = 20;
    private static final Map<ServerLevel, Set<ServerGamePacketListenerImpl>> WAITING_FOR_ATLAS = new HashMap<>();
    private static final Map<UUID, ClientStream> STREAMS = new HashMap<>();
    private static final LocalHandoffs HANDOFFS = new LocalHandoffs();
    private static final Map<UUID, ProgressObserver> PROGRESS_OBSERVERS = new HashMap<>();
    private static final Map<ServerLevel, PreviewJob> PREVIEW_JOBS = new WeakHashMap<>();
    private static final Map<ServerLevel, Overview> OVERVIEWS = new WeakHashMap<>();
    private static final ExecutorService PREVIEW_EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "RingWorld staged terrain preview");
        thread.setDaemon(true);
        return thread;
    });
    private static PayloadTransport transport = new PayloadTransport() {
        @Override public boolean canSend(ServerPlayer player, RingPayload.Type<?> type) { return false; }
        @Override public void send(ServerPlayer player, RingPayload payload) {
            throw new IllegalStateException("RingWorld server payload transport is not configured");
        }
    };

    private RingTerrainAtlasServer() { }

    public static void configureTransport(PayloadTransport adapter) {
        if (adapter == null) throw new IllegalArgumentException("payload transport is required");
        transport = adapter;
    }

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var generationRate = Commands.literal("chunk_gen_rate")
                .executes(context -> chunkGenerationRate(context.getSource(), null))
                .then(Commands.literal("auto").executes(context -> chunkGenerationRate(context.getSource(), 0)));
        for (int rate : new int[] {1, 2, 4, 8}) {
            generationRate.then(Commands.literal(Integer.toString(rate))
                    .executes(context -> chunkGenerationRate(context.getSource(), rate)));
        }
        dispatcher.register(Commands.literal("ringworld")
                        .requires(source -> source.hasPermission(2))
                        .then(generationRate)
                        .then(Commands.literal("building").then(Commands.literal("outside")
                                .then(Commands.literal("on").executes(c -> outsideBuilding(c.getSource(), true)))
                                .then(Commands.literal("off").executes(c -> outsideBuilding(c.getSource(), false)))
                                .then(Commands.literal("show").executes(c -> outsideBuilding(c.getSource(), null)))))
                        .then(Commands.literal("atlas")
                                .then(Commands.literal("status").executes(context -> {
                                    ServerLevel world = context.getSource().getServer().getLevel(Level.OVERWORLD);
                                    context.getSource().sendSuccess(() -> Component.literal(world == null
                                            ? "RingWorld Overworld is unavailable"
                                            : "RingWorld atlas: " + RingAtlasPregenerationService.status(world)), false);
                                    return world == null ? 0 : 1;
                                }))
                                .then(Commands.literal("recolour").executes(context -> {
                                    ServerLevel world = context.getSource().getServer().getLevel(Level.OVERWORLD);
                                    if (world == null) return 0;
                                    String result = RingAtlasPregenerationService.recolour(world);
                                    context.getSource().sendSuccess(() -> Component.literal("RingWorld Atlas " + result), false);
                                    return 1;
                                }))
                                .then(Commands.literal("start").executes(context -> control(
                                        context.getSource().getServer().getLevel(Level.OVERWORLD),
                                        AtlasPregenerationAction.START, context.getSource())))
                                .then(Commands.literal("pause").executes(context -> control(
                                        context.getSource().getServer().getLevel(Level.OVERWORLD),
                                        AtlasPregenerationAction.PAUSE, context.getSource())))
                                .then(Commands.literal("resume").executes(context -> control(
                                        context.getSource().getServer().getLevel(Level.OVERWORLD),
                                        AtlasPregenerationAction.RESUME, context.getSource()))))
                        .then(Commands.literal("sky")
                                .executes(context -> querySky(context.getSource()))
                                .then(Commands.argument("backdrop", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                new String[] {"atmosphere", "night", "void"}, builder))
                                        .executes(context -> setSkyBackdrop(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "backdrop")))))
                        .then(Commands.literal("sun")
                                .executes(context -> querySun(context.getSource()))
                                .then(Commands.argument("style", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                new String[] {"small", "large", "none"}, builder))
                                        .executes(context -> setSunStyle(
                                                context.getSource(),
                                                StringArgumentType.getString(context, "style"))))));
    }

    private static int chunkGenerationRate(CommandSourceStack source, Integer rate) {
        ServerLevel world = source.getServer().getLevel(Level.OVERWORLD);
        if (world == null || !RingAtlasPregenerationService.setChunkGenerationRate(world, rate)) {
            source.sendFailure(Component.literal("RingWorld terrain atlas is unavailable"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("RingWorld chunk generation: "
                + RingAtlasPregenerationService.chunkGenerationRate(world)
                + ". Existing requests finish normally. Setting lasts until the world closes."), rate != null);
        return 1;
    }

    private static int outsideBuilding(CommandSourceStack source, Boolean enabled) {
        ServerLevel world = source.getServer().getLevel(Level.OVERWORLD);
        if (world == null) return 0;
        if (enabled != null) {
            dev.ringworld.world.RingBuildingSettings.get(world).setOutsideBuilding(enabled);
            for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) sendBuildingSettings(player);
        }
        source.sendSuccess(() -> Component.literal("RingWorld outside building: "
                + (dev.ringworld.world.RingBuildingSettings.get(world).outsideBuilding() ? "on" : "off")
                + (Boolean.FALSE.equals(enabled) ? ". Existing builds are kept." : ".")), enabled != null);
        return 1;
    }

    public static void sendBuildingSettings(ServerPlayer player) {
        ServerLevel world = player.level().getServer().getLevel(Level.OVERWORLD);
        if (world == null) return;
        var payload = new dev.ringworld.net.RingBuildingSettingsPayload(
                dev.ringworld.world.RingWorldSettings.get(world).layoutFingerprint(),
                dev.ringworld.world.RingBuildingSettings.get(world).outsideBuilding(), canControl(player));
        if (transport.canSend(player, dev.ringworld.net.RingBuildingSettingsPayload.ID)) transport.send(player, payload);
    }

    public static void controlBuilding(ServerPlayer player, long fingerprint, boolean enabled) {
        ServerLevel world = player.level().getServer().getLevel(Level.OVERWORLD);
        if (world == null || player.level().dimension() != Level.OVERWORLD) return;
        if (dev.ringworld.world.RingWorldSettings.get(world).layoutFingerprint() != fingerprint || !canControl(player)) {
            sendBuildingSettings(player);
            return;
        }
        dev.ringworld.world.RingBuildingSettings.get(world).setOutsideBuilding(enabled);
        for (ServerPlayer viewer : world.getServer().getPlayerList().getPlayers()) sendBuildingSettings(viewer);
    }

    private static int querySky(CommandSourceStack source) {
        RingSkyProfile profile = currentSkyProfile(source);
        if (profile == null) return 0;
        source.sendSuccess(() -> Component.literal(
                "RingWorld sky is " + profile.backdrop().label() + "."), false);
        return 1;
    }

    private static int querySun(CommandSourceStack source) {
        RingSkyProfile profile = currentSkyProfile(source);
        if (profile == null) return 0;
        source.sendSuccess(() -> Component.literal(
                "RingWorld sun is " + profile.lightSource().label() + "."), false);
        return 1;
    }

    private static int setSkyBackdrop(CommandSourceStack source, String name) {
        final RingSkyProfile.Backdrop backdrop;
        try {
            backdrop = RingSkyCommandModel.parseBackdrop(name);
        } catch (IllegalArgumentException exception) {
            source.sendFailure(Component.literal(exception.getMessage()));
            return 0;
        }
        RingSkyProfile current = currentSkyProfile(source);
        if (current == null) return 0;
        RingSkyProfile updated = RingSkyCommandModel.withBackdrop(current, backdrop);
        if (!publishSkyProfile(source, updated)) return 0;
        source.sendSuccess(() -> Component.literal(
                "RingWorld sky changed to " + backdrop.label() + "."), true);
        return 1;
    }

    private static int setSunStyle(CommandSourceStack source, String name) {
        final RingSkyProfile.LightSource lightSource;
        try {
            lightSource = RingSkyCommandModel.parseLightSource(name);
        } catch (IllegalArgumentException exception) {
            source.sendFailure(Component.literal(exception.getMessage()));
            return 0;
        }
        RingSkyProfile current = currentSkyProfile(source);
        if (current == null) return 0;
        RingSkyProfile updated = RingSkyCommandModel.withLightSource(current, lightSource);
        if (!publishSkyProfile(source, updated)) return 0;
        source.sendSuccess(() -> Component.literal(
                "RingWorld sun changed to " + lightSource.label() + "."), true);
        return 1;
    }

    private static RingSkyProfile currentSkyProfile(CommandSourceStack source) {
        ServerLevel world = source.getServer().getLevel(Level.OVERWORLD);
        if (world == null) {
            source.sendFailure(Component.literal("RingWorld Overworld is unavailable."));
            return null;
        }
        try {
            return RingSkySettings.get(world).profile();
        } catch (RuntimeException exception) {
            RingWorldMod.LOGGER.warn("Could not read RingWorld sky settings", exception);
            source.sendFailure(Component.literal("RingWorld sky settings are unavailable."));
            return null;
        }
    }

    private static boolean publishSkyProfile(CommandSourceStack source, RingSkyProfile profile) {
        ServerLevel world = source.getServer().getLevel(Level.OVERWORLD);
        if (world == null) {
            source.sendFailure(Component.literal("RingWorld Overworld is unavailable."));
            return false;
        }
        try {
            RingSkySettings.setProfile(world, profile);
        } catch (RuntimeException exception) {
            RingWorldMod.LOGGER.warn("Could not update RingWorld sky settings", exception);
            source.sendFailure(Component.literal("RingWorld sky settings could not be updated."));
            return false;
        }
        RingSkyProfilePayload payload = RingSkyProfilePayload.from(profile);
        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            try {
                if (transport.canSend(player, RingSkyProfilePayload.ID)) {
                    transport.send(player, payload);
                }
            } catch (RuntimeException exception) {
                RingWorldMod.LOGGER.warn("Could not send the RingWorld sky profile to {}",
                        player.getName().getString(), exception);
            }
        }
        return true;
    }

    public static void load(ServerLevel world) { load(world, true); }
    public static void load(ServerLevel world, boolean allowBackgroundAutostart) {
        RingAtlasPregenerationService.load(world, allowBackgroundAutostart);
        Set<ServerGamePacketListenerImpl> waiting = WAITING_FOR_ATLAS.remove(world);
        if (waiting == null) return;
        for (ServerGamePacketListenerImpl connection : waiting) {
            ServerPlayer player = connection.player;
            if (world.getServer().getPlayerList().getPlayer(player.getUUID()) == player
                    && player.connection == connection) sendMetadata(player);
        }
    }
    public static void unload(ServerLevel world) {
        WAITING_FOR_ATLAS.remove(world);
        RingUltraServer.unload(world);
        RingAtlasPregenerationService.unload(world);
        STREAMS.entrySet().removeIf(entry -> entry.getValue().world == world);
        HANDOFFS.unload(world);
        PROGRESS_OBSERVERS.entrySet().removeIf(entry -> entry.getValue().world == world);
        PreviewJob previewJob = PREVIEW_JOBS.remove(world);
        if (previewJob != null) previewJob.cancel();
        Overview overview = OVERVIEWS.remove(world);
        if (overview != null) overview.cancel();
    }
    public static void captureLoadedChunk(ServerLevel world, LevelChunk chunk) {
        RingAtlasPregenerationService.captureLoadedChunk(world, chunk);
    }

    public static void tick(ServerLevel world) {
        RingAtlasPregenerationService.tick(world);
        cancelPreviewIfAuthoritative(world);
        if (world.getGameTime() % RingAtlasPregenerationService.TILE_PUBLICATION_INTERVAL_TICKS == 0) {
            queueDirtyTiles(world, RingAtlasPregenerationService.drainDirtyTiles(world));
        }
        streamTiles(world);
        RingUltraServer.tick(world, transport);
        publishObservedStatus(world);
    }

    /** Sent after geometry acknowledgement, before the client asks for missing tiles. */
    public static void sendMetadata(ServerPlayer player) {
        HANDOFFS.remove(player.getUUID());
        ServerLevel overworld = player.level().getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) return;
        if (!transport.canSend(player, RingTerrainAtlasMetadataPayload.ID)
                || !transport.canSend(player, RingTerrainAtlasTilePayload.ID)
                || !transport.canSend(player, RingTerrainAtlasRevisionPayload.ID)
                || !transport.canSend(player, RingTerrainPreviewPayload.ID)) {
            player.connection.disconnect(Component.literal(
                    "RingWorld client terrain-atlas protocol is missing or out of date."));
            return;
        }
        // The geometry ACK is consumed exactly once. Deliver its metadata when the
        // authoritative Atlas attaches if this connection acknowledged during load.
        if (RingAtlasPregenerationService.active(overworld).isEmpty()) {
            WAITING_FOR_ATLAS.computeIfAbsent(overworld, ignored -> new HashSet<>()).add(player.connection);
            RingWorldMod.LOGGER.info("Deferring RingWorld Atlas metadata for {} until Overworld Atlas load",
                    player.getName().getString());
            return;
        }
        RingTerrainAtlas atlas = RingAtlasPregenerationService.atlas(overworld);
        sendBuildingSettings(player);
        RingWorldMod.LOGGER.info("[atlas-cache-identity] server revision={} content={} complete={}",
                atlas.revision(), Long.toUnsignedString(atlas.contentFingerprint(), 16), atlas.isComplete());
        transport.send(player, new RingTerrainAtlasMetadataPayload(atlas.worldHash(), atlas.sampleStep(),
                atlas.columns(), atlas.rows(), RingTerrainAtlas.TILE_SIZE, atlas.presentCount(), atlas.isComplete(),
                atlas.revision(), atlas.contentFingerprint()));
        if (!atlas.isComplete()) sendPreview(player, overworld, atlas);
        // Geometry acknowledgement is the first point at which a client can
        // safely bind this status to a RingWorld layout.
        PROGRESS_OBSERVERS.put(player.getUUID(), new ProgressObserver(overworld));
        sendPregenerationStatus(player, overworld, Optional.empty());
    }

    private static void sendPreview(ServerPlayer player, ServerLevel world,
                                    RingTerrainAtlas atlas) {
        if (Boolean.getBoolean("ringworld.disableSeedPreview")) return;
        PreviewJob job = PREVIEW_JOBS.get(world);
        if (job != null && job.state.worldHash() != atlas.worldHash()) {
            job.cancel();
            PREVIEW_JOBS.remove(world);
            job = null;
        }
        if (job == null) {
            RingTerrainPreviewGenerator.Input input = RingTerrainPreviewGenerator.capture(
                    world, atlas.worldHash(), atlas.geometry());
            if (input == null) {
                RingWorldMod.LOGGER.warn(
                        "RingWorld terrain preview requires an isolated noise-generator input");
                return;
            }
            job = new PreviewJob(atlas.worldHash());
            PREVIEW_JOBS.put(world, job);
            startPreviewJob(world, job, input);
        }
        job.subscribers.add(player.getUUID());
        RingTerrainPreviewJobState.Snapshot latest = job.state.latest();
        if (latest != null) {
            sendPreviewPayload(player, atlas.worldHash(), latest.data(), latest.stage());
        }
    }

    private static void startPreviewJob(ServerLevel world, PreviewJob job,
                                        RingTerrainPreviewGenerator.Input input) {
        job.future = PREVIEW_EXECUTOR.submit(() -> {
            try {
                RingTerrainPreviewGenerator.IsolatedInput isolated =
                        RingTerrainPreviewGenerator.isolate(input);
                if (isolated == null || job.state.cancelled()) return;
                for (RingTerrainPreviewStage stage : RingTerrainPreviewStage.values()) {
                    if (job.state.cancelled()) return;
                    RingTerrainPreview preview = RingTerrainPreviewGenerator.generate(isolated, stage);
                    if (job.state.cancelled()) return;
                    byte[] encoded = preview.encode();
                    if (job.state.cancelled()) return;
                    world.getServer().execute(() ->
                            publishPreview(world, job, stage, encoded));
                }
            } catch (CancellationException ignored) {
                // World unload, last-subscriber disconnect, or Atlas completion.
            } catch (IOException | RuntimeException exception) {
                RingWorldMod.LOGGER.warn(
                        "Could not build staged RingWorld terrain preview; retaining the last available stage",
                        exception);
            }
        });
    }

    private static void publishPreview(ServerLevel world, PreviewJob job,
                                       RingTerrainPreviewStage stage, byte[] encoded) {
        if (PREVIEW_JOBS.get(world) != job || job.subscribers.isEmpty()) return;
        RingTerrainAtlas current;
        try { current = RingAtlasPregenerationService.atlas(world); }
        catch (IllegalStateException ignored) { cancelPreview(world, job); return; }
        if (current.isComplete()
                || !job.state.publish(current.worldHash(), stage, encoded)) {
            if (current.isComplete() || current.worldHash() != job.state.worldHash()) {
                cancelPreview(world, job);
            }
            return;
        }
        for (ServerPlayer player : world.players()) {
            if (job.subscribers.contains(player.getUUID())
                    && transport.canSend(player, RingTerrainPreviewPayload.ID)) {
                sendPreviewPayload(player, current.worldHash(), encoded, stage);
            }
        }
    }

    private static void sendPreviewPayload(ServerPlayer player, long worldHash,
                                           byte[] encoded, RingTerrainPreviewStage stage) {
        transport.send(player, new RingTerrainPreviewPayload(
                worldHash, stage.wireValue(), encoded));
        RingWorldMod.LOGGER.info(
                "Sent RingWorld {} seed preview to {} ({} KiB compressed)",
                stage.logLabel(), player.getName().getString(),
                Math.max(1, encoded.length / 1_024));
    }

    private static void cancelPreviewIfAuthoritative(ServerLevel world) {
        PreviewJob job = PREVIEW_JOBS.get(world);
        if (job == null) return;
        try {
            if (RingAtlasPregenerationService.atlas(world).isComplete()) {
                cancelPreview(world, job);
            }
        } catch (IllegalStateException ignored) {
            cancelPreview(world, job);
        }
    }

    private static void cancelPreview(ServerLevel world, PreviewJob job) {
        if (PREVIEW_JOBS.remove(world, job)) job.cancel();
    }

    // Server thread only. Observe the normal dirty queue during the short
    // gap from taking a memory snapshot to receiving its subscription.
    // Nothing may be published until that same player confirms the copy.
    public static void holdLocalChanges(ServerLevel world, RingTerrainAtlas atlas) {
        var server = world.getServer();
        if (server.isDedicatedServer() || !atlas.isComplete()) return;
        for (var player : world.players()) {
            if (server.isSingleplayerOwner(player.getGameProfile())) {
                HANDOFFS.put(player.getUUID(), new LocalHandoff(player, world, atlas, world.getGameTime()));
                return;
            }
        }
    }

    static final class LocalHandoffs {
        static final int MAX_TILES = 64;
        private final Map<UUID, LocalHandoff> pending = new HashMap<>();

        void put(UUID id, LocalHandoff handoff) { pending.put(id, handoff); }
        LocalHandoff remove(UUID id) { return pending.remove(id); }
        void unload(ServerLevel world) { pending.values().removeIf(h -> h.stream.world == world); }

        void publish(ServerLevel world, long now, Set<RingAtlasPregenerationService.TileCoordinate> dirty) {
            if (pending.isEmpty()) return;
            pending.values().removeIf(held -> {
                if (held.stream.world != world) return false;
                if (now >= held.deadline) return true;
                for (var tile : dirty) {
                    held.stream.queueChange(tile);
                    if (held.stream.changes.size() > MAX_TILES) return true;
                }
                return false;
            });
        }
    }

    static final class LocalHandoff {
        private final ServerPlayer owner;
        private final RingTerrainAtlas source;
        private final long fingerprint;
        private final long deadline;
        final ClientStream stream;

        LocalHandoff(ServerPlayer owner, ServerLevel world, RingTerrainAtlas atlas, long now) {
            this.owner = owner;
            source = atlas;
            fingerprint = atlas.contentFingerprint();
            deadline = now + 100;
            stream = new ClientStream(world, atlas, atlas.revision());
        }

        boolean matches(ServerPlayer player, RingTerrainAtlas atlas, long revision, long content, long now,
                        boolean dirtyPending) {
            return owner == player && source == atlas && now < deadline && atlas.isComplete()
                    && atlas.revision() > revision && stream.committedRevision == revision && fingerprint == content
                    && (atlas.contentFingerprint() == content || !stream.changes.isEmpty() || dirtyPending);
        }
    }

    /** Subscribe first, then remove only groups verified against this owner's live contents.
     * Both steps run on the server thread before the first capture. */
    public static void requestResume(ServerPlayer player, RingAtlasResumePayload request) {
        ServerLevel world = player.level().getServer().getLevel(Level.OVERWORLD);
        if (world == null) return;
        RingTerrainAtlas atlas;
        try { atlas = RingAtlasPregenerationService.atlas(world); }
        catch (IllegalStateException unavailable) { return; }
        if (atlas.worldHash() != request.worldHash()) return;
        requestTiles(player, request.worldHash(), 0L, false, 0L);
        ClientStream stream = STREAMS.get(player.getUUID());
        if (stream == null || stream.transfer == null || stream.world != world
                || !transport.canSend(player, RingAtlasResumeResult.ID)) return;
        if (request.sampleStep() != atlas.sampleStep() || request.columns() != atlas.columns()
                || request.rows() != atlas.rows()) return;
        byte[] selected = RingAtlasResume.select(atlas, request.offer());
        // A cold response starts with a normal batch. The client never exposes
        // a single cached sample unless this acceptance arrives first.
        if (selected.length == 0) return;
        int skipped = stream.resume(selected);
        transport.send(player, new RingAtlasResumeResult(atlas.worldHash(), atlas.revision(),
                atlas.contentFingerprint(), selected));
        RingWorldMod.LOGGER.info("Resuming Atlas for {} at revision {} with {} verified tiles, {} remaining",
                player.getName().getString(), atlas.revision(), skipped, stream.initialTiles.cardinality());
    }

    public static void requestTiles(ServerPlayer player, long worldHash, long clientRevision,
                                    boolean cacheComplete, long clientContentFingerprint) {
        ServerLevel overworld = player.level().getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) return;
        RingTerrainAtlas atlas;
        try { atlas = RingAtlasPregenerationService.atlas(overworld); }
        catch (IllegalStateException ignored) { return; }
        if (atlas.worldHash() != worldHash || clientRevision < 0L) return;
        boolean exactCompleteCache = cacheComplete && atlas.isComplete()
                && dev.ringworld.world.RingAtlasCacheIdentity.matches(atlas.revision(), atlas.contentFingerprint(),
                        clientRevision, clientContentFingerprint);
        var held = HANDOFFS.remove(player.getUUID());
        if (!exactCompleteCache && cacheComplete && held != null && held.stream.world == overworld
                && held.matches(player, atlas, clientRevision, clientContentFingerprint, overworld.getGameTime(),
                        RingAtlasPregenerationService.hasPendingDirtyTiles(overworld))) {
            STREAMS.put(player.getUUID(), held.stream);
            RingWorldMod.LOGGER.info("Continuing local Atlas revision {} at {} with {} queued tiles",
                    clientRevision, atlas.revision(), held.stream.changes.size());
            return;
        }
        ClientStream stream = new ClientStream(overworld, atlas,
                exactCompleteCache ? clientRevision : -1L,
                !exactCompleteCache && atlas.isComplete() && player.level() == overworld
                        ? RingAtlasTileOrder.around(atlas, player.getX(), player.getZ()) : null);
        STREAMS.put(player.getUUID(), stream);
        // Away from the Overworld the normal cursor already walks canonical tiles.
        if (!cacheComplete && stream.canBatch(atlas) && transport.canSend(player, RingAtlasBatchPayload.ID)) {
            stream.transfer = new RingAtlasTransfer(worldHash);
        }
        if (stream.awaitingOverview() && !Boolean.getBoolean("ringworld.disableSeedPreview")
                && transport.canSend(player, RingTerrainPreviewPayload.ID)) {
            try {
                Overview job = OVERVIEWS.get(overworld);
                if (job == null || !job.reusable(atlas)) {
                    if (job != null) job.cancel();
                    job = new Overview(atlas, PREVIEW_EXECUTOR);
                    OVERVIEWS.put(overworld, job);
                }
                stream.attachOverview(job);
            } catch (RuntimeException exception) {
                RingWorldMod.LOGGER.warn("Could not start Atlas overview. Tile transfer continues", exception);
            }
        }
        if (!exactCompleteCache) {
            RingWorldMod.LOGGER.info("Streaming {} populated RingWorld terrain atlas tiles to {}",
                    stream.initialTiles.cardinality(), player.getName().getString());
        }
    }

    /** Starts observing status; the request is ignored outside the loaded RingWorld Overworld. */
    public static void requestPregenerationStatus(ServerPlayer player, long worldHash) {
        ServerLevel world = player.serverLevel();
        if (world.dimension() != Level.OVERWORLD) return;
        RingTerrainAtlas atlas;
        try { atlas = RingAtlasPregenerationService.atlas(world); }
        catch (IllegalStateException ignored) { return; }
        if (atlas.worldHash() != worldHash) return;
        PROGRESS_OBSERVERS.put(player.getUUID(), new ProgressObserver(world));
        sendPregenerationStatus(player, world, Optional.empty());
    }

    /** Server-thread action gateway. Every request rechecks world and player authority. */
    public static void controlPregeneration(ServerPlayer player, long worldHash, AtlasPregenerationAction action) {
        ServerLevel world = player.serverLevel();
        if (world.dimension() != Level.OVERWORLD) return;
        RingTerrainAtlas atlas;
        try { atlas = RingAtlasPregenerationService.atlas(world); }
        catch (IllegalStateException ignored) { return; }
        PROGRESS_OBSERVERS.put(player.getUUID(), new ProgressObserver(world));
        if (atlas.worldHash() != worldHash) {
            sendPregenerationStatus(player, world, Optional.of("This map belongs to another RingWorld layout."));
            return;
        }
        if (!canControl(player)) {
            sendPregenerationStatus(player, world, Optional.of(
                    "You can view progress, but only the world owner or a gamemaster can control generation."));
            return;
        }
        try {
            AtlasPregenerationHandle handle = RingAtlasPregenerationService.active(world).orElse(null);
            AtlasPregenerationState state = handle == null ? null : handle.progress().state();
            switch (action) {
                case START -> {
                    if (state == AtlasPregenerationState.COMPLETE) {
                        sendPregenerationStatus(player, world, Optional.of("The complete atlas is already saved."));
                        return;
                    }
                    if (state == AtlasPregenerationState.RUNNING || state == AtlasPregenerationState.PAUSED
                            || state == AtlasPregenerationState.SAVING) {
                        sendPregenerationStatus(player, world, Optional.of("Generation is already active."));
                        return;
                    }
                    // Mode is an adapter intent, not permission to make a second
                    // writer: matching conservative policies reuse the loaded job.
                    RingAtlasPregenerationService.pregenerate(world,
                            AtlasPregenerationOptions.interactiveDefaults(), progress -> { });
                }
                case PAUSE -> {
                    if (state != AtlasPregenerationState.RUNNING) {
                        sendPregenerationStatus(player, world, Optional.of("Generation is not currently running."));
                        return;
                    }
                    handle.pause();
                }
                case RESUME -> {
                    if (state != AtlasPregenerationState.PAUSED) {
                        sendPregenerationStatus(player, world, Optional.of("Generation is not paused."));
                        return;
                    }
                    handle.resume();
                }
                case CANCEL -> {
                    if (state != AtlasPregenerationState.RUNNING && state != AtlasPregenerationState.PAUSED) {
                        sendPregenerationStatus(player, world, Optional.of("There is no running generation to cancel."));
                        return;
                    }
                    handle.cancel();
                }
            }
            sendPregenerationStatus(player, world, Optional.empty());
        } catch (RuntimeException exception) {
            RingWorldMod.LOGGER.warn("Rejected atlas generation action {} from {}", action,
                    player.getName().getString(), exception);
            sendPregenerationStatus(player, world, Optional.of(
                    Optional.ofNullable(exception.getMessage()).orElse("Generation request could not be completed.")));
        }
    }

    /** Fabric lifecycle adapter calls this on disconnect so old observer state cannot leak into a new session. */
    public static void requestUltra(ServerPlayer player, dev.ringworld.net.RingUltraRequest request) {
        if (transport.canSend(player, dev.ringworld.net.RingUltraPayload.ID)) RingUltraServer.request(player, request);
    }

    public static void clearPlayer(ServerPlayer player) {
        RingUltraServer.disconnect(player);
        UUID playerId = player.getUUID();
        WAITING_FOR_ATLAS.values().removeIf(waiting -> {
            waiting.remove(player.connection);
            return waiting.isEmpty();
        });
        STREAMS.remove(playerId);
        HANDOFFS.remove(playerId);
        PROGRESS_OBSERVERS.remove(playerId);
        var iterator = PREVIEW_JOBS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ServerLevel, PreviewJob> entry = iterator.next();
            PreviewJob job = entry.getValue();
            job.subscribers.remove(playerId);
            if (job.subscribers.isEmpty()) {
                iterator.remove();
                job.cancel();
            }
        }
    }

    public static String status(ServerLevel world) { return RingAtlasPregenerationService.status(world); }

    private static boolean canControl(ServerPlayer player) {
        boolean integratedOwner = player.level().getServer().isSingleplayer()
                && player.level().getServer().isSingleplayerOwner(player.getGameProfile());
        boolean gamemaster = player.createCommandSourceStack().hasPermission(2);
        return AtlasPregenerationAccess.canControl(integratedOwner, gamemaster);
    }

    private static void publishObservedStatus(ServerLevel world) {
        long tick = world.getGameTime();
        for (ServerPlayer player : world.players()) {
            ProgressObserver observer = PROGRESS_OBSERVERS.get(player.getUUID());
            if (observer == null || observer.world != world) continue;
            AtlasPregenerationState current = currentState(world);
            if (observer.state != current || tick - observer.lastSentTick >= PROGRESS_INTERVAL_TICKS) {
                sendPregenerationStatus(player, world, Optional.empty());
            }
        }
    }

    private static AtlasPregenerationState currentState(ServerLevel world) {
        return RingAtlasPregenerationService.active(world).map(handle -> handle.progress().state())
                .orElse(AtlasPregenerationState.IDLE);
    }

    private static void sendPregenerationStatus(ServerPlayer player, ServerLevel world, Optional<String> message) {
        if (!transport.canSend(player, RingAtlasPregenerationStatusPayload.ID)) return;
        RingTerrainAtlas atlas;
        try { atlas = RingAtlasPregenerationService.atlas(world); }
        catch (IllegalStateException ignored) { return; }
        long chunks = RingAtlasPregenerationCursor.checkedTotalChunks(atlas.geometry().circumferenceChunks(),
                atlas.geometry().widthChunks());
        AtlasPregenerationProgress progress = RingAtlasPregenerationService.active(world)
                .map(AtlasPregenerationHandle::progress)
                .orElseGet(() -> AtlasPregenerationProgress.snapshot(AtlasPregenerationState.IDLE, 0, chunks,
                        atlas.presentCount(), atlas.presentCount(), atlas.cellCount(),
                        java.time.Duration.ZERO, Optional.empty()));
        AtlasPregenerationStatus status = new AtlasPregenerationStatus(atlas.worldHash(),
                atlas.geometry().circumferenceBlocks(), atlas.geometry().widthBlocks(), RingTerrainAtlas.FORMAT_VERSION,
                atlas.sampleStep(), chunks, atlas.presentChunkCount(), progress, canControl(player), message);
        sendBuildingSettings(player);
        transport.send(player, new RingAtlasPregenerationStatusPayload(status));
        ProgressObserver observer = PROGRESS_OBSERVERS.get(player.getUUID());
        if (observer != null && observer.world == world) {
            observer.lastSentTick = world.getGameTime();
            observer.state = progress.state();
        }
    }

    // Kept as package-visible adapter compatibility seams for storage tests;
    // the authoritative path policy and all load/save work live in the service.
    static Path cachePath(Path dimensionPath) { return RingAtlasPregenerationService.cachePath(dimensionPath); }
    static Path legacyCachePath(Path worldRoot) { return RingAtlasPregenerationService.legacyCachePath(worldRoot); }

    private static int control(ServerLevel world, AtlasPregenerationAction action,
                               net.minecraft.commands.CommandSourceStack source) {
        if (world == null) {
            source.sendFailure(Component.literal("RingWorld Overworld is unavailable"));
            return 0;
        }
        AtlasPregenerationHandle handle = RingAtlasPregenerationService.active(world).orElse(null);
        if (handle == null) {
            source.sendFailure(Component.literal("RingWorld terrain atlas pregeneration is unavailable"));
            return 0;
        }
        AtlasPregenerationState state = handle.progress().state();
        String result;
        switch (RingAtlasCommandPolicy.decide(action, state)) {
            case START -> {
                try {
                    RingAtlasPregenerationService.pregenerate(world,
                            AtlasPregenerationOptions.interactiveDefaults(), progress -> { });
                } catch (IllegalStateException exception) {
                    source.sendFailure(Component.literal(
                            "RingWorld atlas generation could not start: "
                                    + Optional.ofNullable(exception.getMessage())
                                    .orElse("the previous job has not released its resources")));
                    return 0;
                }
                result = state == AtlasPregenerationState.IDLE
                        ? "started from saved progress" : "started";
            }
            case PAUSE -> {
                handle.pause();
                result = "paused";
            }
            case RESUME -> {
                handle.resume();
                result = "resumed";
            }
            case ALREADY_COMPLETE -> result = "is already complete";
            case ALREADY_ACTIVE -> result = "is already active";
            case NOT_RUNNING -> {
                source.sendFailure(Component.literal("RingWorld atlas generation is not running: "
                        + RingAtlasPregenerationService.status(world)));
                return 0;
            }
            case NOT_PAUSED -> {
                source.sendFailure(Component.literal("RingWorld atlas generation is not paused: "
                        + RingAtlasPregenerationService.status(world)));
                return 0;
            }
            case UNSUPPORTED -> {
                source.sendFailure(Component.literal(
                        "Atlas cancellation is available from the RingWorld Map screen."));
                return 0;
            }
            default -> throw new IllegalStateException("unsupported atlas command outcome");
        }
        source.sendSuccess(() -> Component.literal("RingWorld atlas pregeneration " + result
                + ": " + RingAtlasPregenerationService.status(world)), true);
        return 1;
    }

    private static void queueDirtyTiles(ServerLevel world, Set<RingAtlasPregenerationService.TileCoordinate> dirty) {
        HANDOFFS.publish(world, world.getGameTime(), dirty);
        if (dirty.isEmpty()) return;
        for (ClientStream stream : STREAMS.values()) {
            if (stream.world != world) continue;
            for (RingAtlasPregenerationService.TileCoordinate tile : dirty) stream.queueChange(tile);
        }
    }

    /** Optional channel. A receipt can release only this player's next outstanding batch. */
    public static void acknowledgeBatch(ServerPlayer player, RingAtlasBatchReceipt receipt) {
        ClientStream stream = STREAMS.get(player.getUUID());
        // A player can leave the Overworld after a send but before its receipt.
        if (stream != null && stream.transfer != null
                && stream.world == player.level().getServer().getLevel(Level.OVERWORLD)) {
            stream.transfer.receipt(receipt);
        }
    }

    private static void streamTiles(ServerLevel world) {
        RingTerrainAtlas atlas;
        try { atlas = RingAtlasPregenerationService.atlas(world); }
        catch (IllegalStateException ignored) { return; }
        Overview current = OVERVIEWS.get(world);
        if (current != null && (!atlas.isComplete() || current.worldHash != atlas.worldHash())) {
            OVERVIEWS.remove(world);
            current.cancel();
        }
        TileBatch batch = null;
        int receivers = 0;
        // Only players receiving this tick share the Overworld budget.
        for (ServerPlayer player : world.players()) {
            ClientStream stream = STREAMS.get(player.getUUID());
            if (stream != null && stream.world == world && stream.transfer != null) receivers++;
        }
        int burst = Math.min(RingAtlasTransfer.BURST, Math.max(1, 16 / Math.max(1, receivers)));
        for (ServerPlayer player : world.players()) {
            ClientStream stream = STREAMS.get(player.getUUID());
            if (stream == null || stream.world != world || !transport.canSend(player, RingTerrainAtlasTilePayload.ID)) continue;
            byte[] overview = stream.takeOverview(atlas);
            if (overview != null && transport.canSend(player, RingTerrainPreviewPayload.ID)) {
                sendPreviewPayload(player, atlas.worldHash(), overview, RingTerrainPreviewStage.CURRENT);
            }
            RingAtlasTransfer transfer = stream.transfer;
            if (transfer != null) {
                var status = transfer.tick(atlas, stream, payload -> transport.send(player, payload), burst);
                if (status == RingAtlasTransfer.Status.BUSY) continue;
                if (status == RingAtlasTransfer.Status.FALLBACK) {
                    // In-flight positions may have left the original queue. Replay
                    // from the live grid before permitting an ordered revision.
                    RingWorldMod.LOGGER.warn("Retrying Atlas download with ordinary tiles for {}",
                            player.getName().getString());
                    boolean verify = stream.verifyResume;
                    stream = new ClientStream(world, atlas, -1L, atlas.isComplete() ? stream.order : null);
                    stream.verifyResume = verify;
                    STREAMS.put(player.getUUID(), stream);
                } else if (status == RingAtlasTransfer.Status.FINISHED) {
                    RingWorldMod.LOGGER.info("Atlas bulk complete for {} batches={} bytes={} elapsedMs={} maxCaptureUs={}",
                            player.getName().getString(), transfer.sent(), transfer.wireBytes(),
                            transfer.elapsedMs(), transfer.maxCaptureMicros());
                    stream.transfer = null;
                }
                // ORDINARY retains the transfer only to accept late receipts.
                // Its entire unconfirmed window is already in the live queue.
            }
            for (int count = 0; count < STREAM_TILES_PER_TICK && stream.hasTiles(); count++) {
                RingAtlasPregenerationService.TileCoordinate tile = stream.nextTile();
                if (batch == null && world.players().size() > 1) batch = new TileBatch(atlas);
                byte[] data = batch == null ? atlas.encodeTile(tile.x(), tile.z()) : batch.data(tile);
                transport.send(player, new RingTerrainAtlasTilePayload(atlas.worldHash(), tile.x(), tile.z(), data));
            }
            if (!stream.hasTiles() && atlas.isComplete()
                    && !RingAtlasPregenerationService.hasPendingDirtyTiles(world)) {
                if (stream.committedRevision != atlas.revision()
                        && transport.canSend(player, RingTerrainAtlasRevisionPayload.ID)) {
                    if (stream.verifyResume) {
                        // Only the first commit following a resume needs this extra proof.
                        transport.send(player, new RingAtlasResumeResult(atlas.worldHash(),
                                atlas.revision(), atlas.contentFingerprint(), new byte[0]));
                        stream.verifyResume = false;
                    } else {
                        transport.send(player, new RingTerrainAtlasRevisionPayload(
                                atlas.worldHash(), atlas.revision()));
                    }
                    stream.committedRevision = atlas.revision();
                }
            }
        }
    }

    /** One world, one server tick. The two loader transports read these bytes
     * without mutating them. Keep at most two players' tile budgets even if
     * everyone is streaming a different area. */
    static final class TileBatch {
        private final RingTerrainAtlas atlas;
        private final Map<RingAtlasPregenerationService.TileCoordinate, byte[]> encoded = new HashMap<>();
        private long fingerprint;

        TileBatch(RingTerrainAtlas atlas) {
            this.atlas = atlas;
            this.fingerprint = atlas.contentFingerprint();
        }

        byte[] data(RingAtlasPregenerationService.TileCoordinate tile) {
            // A reentrant send hook can edit the world before a revision advances.
            if (fingerprint != atlas.contentFingerprint()) {
                encoded.clear();
                fingerprint = atlas.contentFingerprint();
            }
            byte[] data = encoded.get(tile);
            if (data != null) return data;
            data = atlas.encodeTile(tile.x(), tile.z());
            if (encoded.size() < 2 * STREAM_TILES_PER_TICK) encoded.put(tile, data);
            return data;
        }
    }

    static final class ClientStream {
        private final ServerLevel world;
        private final int columns;
        private final java.util.BitSet initialTiles;
        private final RingAtlasTileOrder order;
        private int initialOrdinal;
        private int nextInitialTile;
        private boolean lastWasChange;
        private final LinkedHashSet<RingAtlasPregenerationService.TileCoordinate> changes = new LinkedHashSet<>();
        private long committedRevision;
        private final boolean completeAtStart;
        private Overview overview;
        private RingAtlasTransfer transfer;
        private boolean verifyResume;

        ClientStream(ServerLevel world, RingTerrainAtlas atlas, long committedRevision) {
            this(world, atlas, committedRevision, null);
        }

        ClientStream(ServerLevel world, RingTerrainAtlas atlas, long committedRevision, RingAtlasTileOrder order) {
            this.world = world;
            this.columns = atlas.tileColumns();
            this.completeAtStart = atlas.isComplete();
            this.initialTiles = committedRevision >= 0 ? new java.util.BitSet() : atlas.populatedTiles();
            this.order = committedRevision < 0 && atlas.isComplete() ? order : null;
            nextInitialTile = this.order == null ? initialTiles.nextSetBit(0) : this.order.index(0);
            this.committedRevision = committedRevision;
        }

        int resume(byte[] selected) {
            int before = initialTiles.cardinality();
            RingAtlasResume.skip(initialTiles, selected);
            verifyResume = true;
            advancePastRetained();
            return before - initialTiles.cardinality();
        }

        private void advancePastRetained() {
            while (nextInitialTile >= 0 && !initialTiles.get(nextInitialTile)) {
                nextInitialTile = order == null ? initialTiles.nextSetBit(nextInitialTile + 1)
                        : order.index(++initialOrdinal);
            }
        }

        // Avoid preview traffic for a warm cache or less than two seconds of tiles.
        boolean awaitingOverview() {
            return committedRevision < 0 && completeAtStart
                    && initialTiles.cardinality() >= STREAM_TILES_PER_TICK * 40;
        }

        boolean canBatch(RingTerrainAtlas atlas) {
            return awaitingOverview() && RingAtlasBatch.supported(atlas);
        }

        void attachOverview(Overview job) {
            if (awaitingOverview()) overview = job;
        }

        /** A slow worker never holds up a tile or publishes over a finished download. */
        byte[] takeOverview(RingTerrainAtlas atlas) {
            Overview pending = overview;
            if (pending == null) return null;
            if (!atlas.isComplete() || pending.worldHash != atlas.worldHash() || nextInitialTile < 0) {
                overview = null;
                return null;
            }
            if (!pending.task.isDone()) return null;
            overview = null;
            return pending.task.isCancelled() ? null : pending.encoded;
        }

        void queueChange(RingAtlasPregenerationService.TileCoordinate tile) {
            // Pending initial tiles will be read live. Newly populated or already-sent tiles need delivery.
            if (!initialTiles.get(tile.z() * columns + tile.x())) changes.add(tile);
        }

        boolean hasTiles() {
            return nextInitialTile >= 0 || !changes.isEmpty();
        }

        boolean hasInitial() { return nextInitialTile >= 0; }
        boolean tookChange() { return lastWasChange; }

        RingAtlasPregenerationService.TileCoordinate nextTile() {
            if (!changes.isEmpty() && (nextInitialTile < 0 || !lastWasChange)) {
                lastWasChange = true;
                var first = changes.iterator();
                var tile = first.next();
                first.remove();
                return tile;
            }
            return nextInitial();
        }

        RingAtlasPregenerationService.TileCoordinate nextInitial() {
            lastWasChange = false;
            int index = nextInitialTile;
            initialTiles.clear(index);
            nextInitialTile = order == null ? initialTiles.nextSetBit(index + 1) : order.index(++initialOrdinal);
            if (verifyResume) advancePastRetained();
            return new RingAtlasPregenerationService.TileCoordinate(index % columns, index / columns);
        }
    }

    private static final class ProgressObserver {
        private final ServerLevel world;
        private long lastSentTick = Long.MIN_VALUE / 2;
        private AtlasPregenerationState state;
        private ProgressObserver(ServerLevel world) { this.world = world; }
    }

    /** One immutable worker snapshot per world. Do not retain a world in the worker. */
    static final class Overview {
        private final long worldHash;
        private final long fingerprint;
        private final FutureTask<Void> task;
        private volatile byte[] encoded;

        Overview(RingTerrainAtlas atlas, Executor executor) {
            worldHash = atlas.worldHash();
            fingerprint = atlas.contentFingerprint();
            RingTerrainAtlas snapshot = atlas.snapshot();
            task = new FutureTask<>(() -> {
                try {
                    encoded = RingTerrainPreview.fromAtlas(snapshot).encode();
                } catch (IOException | RuntimeException exception) {
                    RingWorldMod.LOGGER.warn("Could not prepare Atlas overview. Tile transfer continues", exception);
                }
                return null;
            });
            executor.execute(task);
        }

        boolean reusable(RingTerrainAtlas atlas) {
            return atlas.isComplete() && worldHash == atlas.worldHash() && !task.isCancelled()
                    && (!task.isDone() || (encoded != null && fingerprint == atlas.contentFingerprint()));
        }

        void cancel() { task.cancel(true); }
    }

    private static final class PreviewJob {
        private final RingTerrainPreviewJobState state;
        private final Set<UUID> subscribers = new HashSet<>();
        private Future<?> future;

        private PreviewJob(long worldHash) {
            this.state = new RingTerrainPreviewJobState(worldHash);
        }

        private void cancel() {
            state.cancel();
            if (future != null) future.cancel(true);
        }
    }

    /** Narrow loader-owned payload capability and delivery adapter. */
    public interface PayloadTransport {
        boolean canSend(ServerPlayer player, RingPayload.Type<?> type);
        void send(ServerPlayer player, RingPayload payload);
    }
}
