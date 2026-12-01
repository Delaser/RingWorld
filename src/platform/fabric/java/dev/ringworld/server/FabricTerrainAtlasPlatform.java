package dev.ringworld.server;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import dev.ringworld.net.RingPayload;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.server.level.ServerPlayer;

/** Fabric command and payload transport adapter for the shared atlas coordinator. */
public final class FabricTerrainAtlasPlatform {
    private FabricTerrainAtlasPlatform() { }

    public static final RingTerrainAtlasServer.PayloadTransport TRANSPORT = new RingTerrainAtlasServer.PayloadTransport() {
            @Override
            public boolean canSend(ServerPlayer player, RingPayload.Type<?> type) {
                return ServerPlayNetworking.canSend(player, type.id());
            }

            @Override
            public void send(ServerPlayer player, RingPayload payload) {
                var buffer = PacketByteBufs.create();
                payload.write(buffer);
                ServerPlayNetworking.send(player, payload.type().id(), buffer);
            }
    };

    public static void register() {
        RingTerrainAtlasServer.configureTransport(TRANSPORT);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                RingTerrainAtlasServer.registerCommands(dispatcher));
    }
}
