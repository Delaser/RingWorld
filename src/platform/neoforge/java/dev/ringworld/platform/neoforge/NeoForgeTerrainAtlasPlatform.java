package dev.ringworld.platform.neoforge;

import dev.ringworld.server.RingAtlasPregenerationService;
import dev.ringworld.server.RingTerrainAtlasServer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** NeoForge payload transport adapter for the shared atlas coordinator. */
public final class NeoForgeTerrainAtlasPlatform {
    private NeoForgeTerrainAtlasPlatform() { }

    public static void configure() {
        RingAtlasPregenerationService.configureBlockEmission(BlockState::getLightEmission);
        RingTerrainAtlasServer.configureTransport(new RingTerrainAtlasServer.PayloadTransport() {
            @Override
            public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
                // Batch and voxel channels are optional even after settings acknowledgement.
                return NetworkRegistry.hasChannel(player.connection, type.id());
            }

            @Override
            public void send(ServerPlayer player, CustomPacketPayload payload) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        });
    }
}
