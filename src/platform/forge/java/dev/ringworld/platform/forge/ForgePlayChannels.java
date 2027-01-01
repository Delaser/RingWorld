package dev.ringworld.platform.forge;

import dev.ringworld.net.*;
import dev.ringworld.server.RingTerrainAtlasServer;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import dev.ringworld.platform.forge.mixin.ForgeConnectionAccessor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.event.EventNetworkChannel;
import org.apache.commons.lang3.tuple.Pair;

/** Forge 47 play channels. The versioned channel ID selects the wire format on both loaders. */
public final class ForgePlayChannels implements RingTerrainAtlasServer.PayloadTransport {
    public static final ForgePlayChannels INSTANCE = new ForgePlayChannels();
    private final Map<RingPayload.Type<?>, EventNetworkChannel> channels = new HashMap<>();

    private ForgePlayChannels() { }

    public void register() {
        for (var type : List.of(RingSettingsPayload.ID, RingSkyProfilePayload.ID, RingBuildingSettingsPayload.ID,
                RingAtlasBatchPayload.ID, RingAtlasResumeResult.ID, RingUltraPayload.ID, RingTerrainPreviewPayload.ID, RingTerrainAtlasMetadataPayload.ID, RingTerrainAtlasTilePayload.ID,
                RingTerrainAtlasRevisionPayload.ID, RingAtlasPregenerationStatusPayload.ID)) {
            create(type).addListener((NetworkEvent.ClientCustomPayloadEvent event) -> rejectDirection(event));
        }
        RingServerPlay.register(this::registerServer);
    }

    private static boolean optional(RingPayload.Type<?> type) {
        return type == RingAtlasBatchPayload.ID || type == RingAtlasBatchReceipt.ID
                || type == RingAtlasResumePayload.ID || type == RingAtlasResumeResult.ID
                || type == RingUltraPayload.ID || type == RingUltraRequest.ID;
    }

    private EventNetworkChannel create(RingPayload.Type<?> type) {
        // Forge passes the missing channel's version string, not its ChannelData record.
        java.util.function.Predicate<String> compatible = optional(type)
                ? NetworkRegistry.acceptMissingOr("1") : "1"::equals;
        EventNetworkChannel channel = NetworkRegistry.newEventChannel(type.id(), () -> "1", compatible, compatible);
        channels.put(type, channel);
        return channel;
    }

    private <T extends RingPayload> void registerServer(RingPayload.Type<T> type, BiConsumer<T, ServerPlayer> handler) {
        EventNetworkChannel channel = create(type);
        channel.addListener((NetworkEvent.ServerCustomPayloadEvent event) -> rejectDirection(event));
        channel.addListener((NetworkEvent.ClientCustomPayloadEvent event) ->
                receive(event, NetworkDirection.PLAY_TO_SERVER, type, (payload, context) -> {
                    ServerPlayer player = context.getSender();
                    if (player != null) handler.accept(payload, player);
                }));
    }

    public <T extends RingPayload> void registerClient(RingPayload.Type<T> type, BiConsumer<T, Connection> handler) {
        channels.get(type).addListener((NetworkEvent.ServerCustomPayloadEvent event) ->
                receive(event, NetworkDirection.PLAY_TO_CLIENT, type,
                        (payload, context) -> handler.accept(payload, context.getNetworkManager())));
    }

    private static void rejectDirection(NetworkEvent event) {
        var context = event.getSource().get();
        context.setPacketHandled(true);
        context.getNetworkManager().disconnect(Component.literal("Unexpected RingWorld packet direction"));
    }

    private static <T extends RingPayload> void receive(NetworkEvent event, NetworkDirection expected,
            RingPayload.Type<T> type, BiConsumer<T, NetworkEvent.Context> handler) {
        var context = event.getSource().get();
        if (context.getDirection() != expected) {
            rejectDirection(event);
            return;
        }
        context.setPacketHandled(true);
        T payload = type.decode(event.getPayload());
        context.enqueueWork(() -> handler.accept(payload, context));
    }

    public boolean canSend(Connection connection, RingPayload.Type<?> type) {
        var channel = channels.get(type);
        if (channel == null) return false;
        if (!optional(type) || connection.isMemoryConnection()) return channel.isRemotePresent(connection);
        return negotiated(connection, type);
    }

    private static boolean negotiated(Connection connection, RingPayload.Type<?> type) {
        // Forge also accepts names from vanilla REGISTER. Only the FML handshake
        // establishes an optional peer codec and its version on a remote link.
        var peer = NetworkHooks.getConnectionData(connection);
        return peer != null && "1".equals(peer.getChannels().get(type.id()));
    }

    @Override
    public boolean canSend(ServerPlayer player, RingPayload.Type<?> type) {
        return canSend(((ForgeConnectionAccessor) player.connection).ringworld$connection(), type);
    }

    @Override
    public void send(ServerPlayer player, RingPayload payload) {
        send(((ForgeConnectionAccessor) player.connection).ringworld$connection(), NetworkDirection.PLAY_TO_CLIENT, payload);
    }

    public static void send(Connection connection, NetworkDirection direction, RingPayload payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        payload.write(buffer);
        connection.send(direction.buildPacket(Pair.of(buffer, 0), payload.type().id()).getThis());
    }
}
