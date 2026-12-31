package dev.ringworld.platform.neoforge;

import dev.ringworld.server.RingTerrainAtlasServer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** NeoForge payload transport adapter for the shared atlas coordinator. */
public final class NeoForgeTerrainAtlasPlatform {
    private NeoForgeTerrainAtlasPlatform() { }

    public static void configure() {
        RingTerrainAtlasServer.configureTransport(new RingTerrainAtlasServer.PayloadTransport() {
            @Override
            public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
                // Batch and Ultra are optional. A successful settings handshake
                // only guarantees the required baseline play channels.
                return player.connection != null && NetworkRegistry.hasChannel(player.connection, type.id());
            }

            @Override
            public void send(ServerPlayer player, CustomPacketPayload payload) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        });
    }
}
