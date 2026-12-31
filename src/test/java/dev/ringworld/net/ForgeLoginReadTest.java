package dev.ringworld.net;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ForgeLoginReadTest {
    @Test void onlyAnActiveAutoReadingLoginClientMayRearmAfterTheQueuedEnable() throws Exception {
        String name = "dev.ringworld.platform.forge.ForgeLoginRead";
        if (getClass().getClassLoader().getResource(name.replace('.', '/') + ".class") == null) return;
        var after = Class.forName(name).getMethod("afterLogin", Channel.class, PacketFlow.class);
        int[] reads = {0};
        var socket = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override public void read(ChannelHandlerContext context) { reads[0]++; }
        });
        try {
            var protocol = socket.attr(Connection.ATTRIBUTE_PROTOCOL);
            protocol.set(ConnectionProtocol.LOGIN);
            socket.config().setAutoRead(false);
            socket.eventLoop().execute(() -> socket.config().setAutoRead(true));
            reads[0] = 0;
            after.invoke(null, socket, PacketFlow.CLIENTBOUND);
            assertEquals(0, reads[0]);
            socket.runPendingTasks();
            assertEquals(2, reads[0]); // Native transition followed by the queued read.
            after.invoke(null, socket, PacketFlow.SERVERBOUND);
            socket.runPendingTasks();
            after.invoke(null, socket, PacketFlow.CLIENTBOUND);
            protocol.set(ConnectionProtocol.PLAY);
            socket.runPendingTasks();
            protocol.set(ConnectionProtocol.LOGIN);
            after.invoke(null, socket, PacketFlow.CLIENTBOUND);
            socket.config().setAutoRead(false);
            socket.runPendingTasks();
            assertEquals(2, reads[0]);
        } finally {
            socket.finishAndReleaseAll();
        }
    }
}
