package dev.ringworld.net;

import dev.ringworld.server.FabricTerrainAtlasPlatform;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class RingWorldNetworking {
    private RingWorldNetworking() { }

    public static void registerServer() {
        RingServerPlay.register(RingWorldNetworking::receive);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RingServerPlay.disconnect(handler.player));
        ServerTickEvents.END_SERVER_TICK.register(RingServerPlay::expireAcknowledgements);
    }

    private static <T extends RingPayload> void receive(RingPayload.Type<T> type, BiConsumer<T, ServerPlayer> handler) {
        ServerPlayNetworking.registerGlobalReceiver(type.id(), (server, player, connection, buffer, sender) -> {
            T payload = type.decode(buffer);
            server.execute(() -> handler.accept(payload, player));
        });
    }

    public static void sendSettings(ServerPlayer player) {
        RingServerPlay.sendSettings(player, FabricTerrainAtlasPlatform.TRANSPORT);
    }
}
