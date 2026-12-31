package dev.ringworld.platform.forge;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;

/** Restore socket interest after Forge's queued protocol transition. */
public final class ForgeLoginRead {
    private ForgeLoginRead() {}

    public static void afterLogin(Channel channel, PacketFlow receiving) {
        if (receiving != PacketFlow.CLIENTBOUND) return;
        // An older handshake enable can overtake Netty's queued clearReadPending.
        // The LOGIN enable then sees autoRead already true and skips beginRead.
        // Run behind Forge's own enable, never overriding a deliberate pause.
        channel.eventLoop().execute(() -> {
            if (channel.isActive() && channel.config().isAutoRead()
                    && channel.attr(Connection.ATTRIBUTE_PROTOCOL).get() == ConnectionProtocol.LOGIN) {
                channel.read();
            }
        });
    }
}
