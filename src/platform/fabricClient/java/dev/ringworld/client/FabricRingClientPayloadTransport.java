package dev.ringworld.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import dev.ringworld.net.RingPayload;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;

/** Fabric outbound payload adapter for shared client code. */
public final class FabricRingClientPayloadTransport implements RingClientPayloadTransport.Adapter {
    @Override
    public boolean canSend(RingPayload.Type<?> type) {
        return ClientPlayNetworking.canSend(type.id());
    }

    @Override
    public void send(RingPayload payload) {
        var buffer = PacketByteBufs.create();
        payload.write(buffer);
        ClientPlayNetworking.send(payload.type().id(), buffer);
    }

    static <T extends RingPayload> void receive(RingPayload.Type<T> type, BiConsumer<T, Minecraft> handler) {
        ClientPlayNetworking.registerGlobalReceiver(type.id(), (client, connection, buffer, sender) -> {
            T payload = type.decode(buffer);
            // Bundled packets may already be on the render thread. A second hop would reorder settings.
            if (client.isSameThread()) handler.accept(payload, client);
            else client.execute(() -> {
                if (client.getConnection() == connection) handler.accept(payload, client);
            });
        });
    }
}
