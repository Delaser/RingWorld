package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.server.RingWorldMultiplayerTest;
import dev.ringworld.server.RingTerrainAtlasServer;
import dev.ringworld.world.RingSkySettings;
import dev.ringworld.world.RingWorldSettings;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;

import java.util.UUID;

import java.util.function.BiConsumer;

/** Server play handlers run on the game thread after each loader decodes the wire payload. */
public final class RingServerPlay {
    private static final RingHandshakeTracker HANDSHAKES = new RingHandshakeTracker();

    private RingServerPlay() { }

    public interface Receivers {
        <T extends RingPayload> void register(RingPayload.Type<T> type, BiConsumer<T, ServerPlayer> handler);
    }

    public static void register(Receivers receivers) {
        receivers.register(RingSettingsAckPayload.ID, (payload, player) ->
                validateAcknowledgement(payload, player.connection));
        receivers.register(RingBuildingControlPayload.ID, (payload, player) -> {
            if (requireAcknowledged(player)) {
                RingTerrainAtlasServer.controlBuilding(player, payload.fingerprint(), payload.enabled());
            }
        });
        receivers.register(RingMultiplayerTestPayload.ID, (payload, player) -> {
            if (!Boolean.getBoolean("ringworld.multiplayerTest") || !requireAcknowledged(player)) return;
            RingWorldMultiplayerTest.recordClientResult(payload.role(), payload.phase(), payload.passed());
            RingWorldMod.LOGGER.info("[multiplayer:{}] client phase={} passed={} value={} player={}",
                    payload.role(), payload.phase(), payload.passed(), payload.value(), player.getName().getString());
        });
        receivers.register(RingAtlasResumePayload.ID, (payload, player) -> {
            if (requireAcknowledged(player)) RingTerrainAtlasServer.requestResume(player, payload);
        });
        receivers.register(RingAtlasBatchReceipt.ID, (payload, player) -> {
            if (requireAcknowledged(player)) RingTerrainAtlasServer.acknowledgeBatch(player, payload);
        });
        receivers.register(RingUltraRequest.ID, (payload, player) -> {
            if (requireAcknowledged(player)) RingTerrainAtlasServer.requestUltra(player, payload);
        });
        receivers.register(RingTerrainAtlasRequestPayload.ID, (payload, player) -> {
            if (requireAcknowledged(player)) {
                RingTerrainAtlasServer.requestTiles(player, payload.worldHash(), payload.revision(),
                        payload.cacheComplete(), payload.contentFingerprint());
            }
        });
        receivers.register(RingAtlasPregenerationStatusRequestPayload.ID, (payload, player) -> {
            if (requireAcknowledged(player)) RingTerrainAtlasServer.requestPregenerationStatus(player, payload.worldHash());
        });
        receivers.register(RingAtlasPregenerationControlPayload.ID, (payload, player) -> {
            if (requireAcknowledged(player)) RingTerrainAtlasServer.controlPregeneration(player, payload.worldHash(), payload.action());
        });
    }

    public static void disconnect(ServerPlayer player) {
        HANDSHAKES.clear(player.getUUID());
        RingTerrainAtlasServer.clearPlayer(player);
    }

    /**
     * Queues immutable geometry immediately behind vanilla's play-login
     * packet.  The loader's PlayerList mixin calls this before any
     * canonical position or chunk packet can reach a fresh client.
     */
    public static void sendSettings(ServerPlayer player, RingTerrainAtlasServer.PayloadTransport transport) {
        ServerGamePacketListenerImpl handler = player.connection;
        ServerLevel overworld = player.level().getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) {
            handler.disconnect(Component.literal(
                    "RingWorld could not load the authoritative Overworld settings."));
            return;
        }
        if (!RingProtocolCapabilities.supportsRequiredClientbound(
                type -> transport.canSend(player, type))) {
            handler.disconnect(Component.literal(
                    "RingWorld client is missing required settings, sky, or preview channels. "
                            + "Install a matching RingWorld client version."));
            return;
        }
        if (!transport.canSend(player, RingTerrainAtlasMetadataPayload.ID)
                || !transport.canSend(player, RingTerrainAtlasTilePayload.ID)
                || !transport.canSend(player, RingTerrainAtlasRevisionPayload.ID)
                || !transport.canSend(player, RingAtlasPregenerationStatusPayload.ID)) {
            handler.disconnect(Component.literal(
                    "RingWorld client feature channels are missing or out of date. Install the matching version."));
            return;
        }
        RingWorldSettings settings = RingWorldSettings.get(overworld);
        HANDSHAKES.begin(player.getUUID(), player.level().getServer().getTickCount());
        transport.send(player, RingSettingsHandshake.payloadFor(
                settings, RingSkySettings.get(overworld).profile()).withNether(overworld));
    }

    private static void validateAcknowledgement(RingSettingsAckPayload payload,
                                                ServerGamePacketListenerImpl handler) {
        ServerLevel overworld = handler.player.level().getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) {
            HANDSHAKES.clear(handler.player.getUUID());
            handler.disconnect(Component.literal(
                    "RingWorld could not validate the authoritative Overworld settings."));
            return;
        }
        RingWorldSettings settings = RingWorldSettings.get(overworld);
        if (!RingSettingsHandshake.accepts(settings, payload)) {
            HANDSHAKES.clear(handler.player.getUUID());
            handler.disconnect(Component.literal("RingWorld geometry/protocol acknowledgement mismatch."));
            return;
        }
        RingHandshakeTracker.AcknowledgementResult result =
                HANDSHAKES.acknowledge(handler.player.getUUID());
        if (result == RingHandshakeTracker.AcknowledgementResult.UNEXPECTED) {
            handler.disconnect(Component.literal(
                    "RingWorld settings acknowledgement was unexpected or expired. Reconnect with a matching client."));
            return;
        }
        if (result == RingHandshakeTracker.AcknowledgementResult.ALREADY_ACKNOWLEDGED) {
            RingWorldMod.LOGGER.debug("Ignoring duplicate RingWorld settings acknowledgement from {}",
                    handler.player.getName().getString());
            return;
        }
        RingWorldMod.LOGGER.info("RingWorld settings acknowledged by {}: {}x{}, format {}",
                handler.player.getName().getString(), settings.circumferenceBlocks(),
                settings.widthBlocks(), payload.formatVersion());
        RingTerrainAtlasServer.sendMetadata(handler.player);
    }

    private static boolean requireAcknowledged(ServerPlayer player) {
        if (HANDSHAKES.isAcknowledged(player.getUUID())) return true;
        player.connection.disconnect(Component.literal(
                "RingWorld handshake is incomplete; reconnect with a matching client."));
        return false;
    }

    public static void expireAcknowledgements(MinecraftServer server) {
        for (UUID playerId : HANDSHAKES.expire(server.getTickCount())) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null) continue;
            RingWorldMod.LOGGER.warn("RingWorld settings acknowledgement timed out for {}",
                    player.getName().getString());
            player.connection.disconnect(Component.literal(
                    "RingWorld handshake timed out. Install the matching client mod and reconnect."));
        }
    }
}
