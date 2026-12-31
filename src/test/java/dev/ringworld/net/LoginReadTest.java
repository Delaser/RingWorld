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

class LoginReadTest {
    @Test void onlyAnActiveAutoReadingLoginClientMayRearmAfterTheQueuedEnable() throws Exception {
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
            LoginRead.afterLogin(socket, PacketFlow.CLIENTBOUND);
            assertEquals(0, reads[0]);
            socket.runPendingTasks();
            assertEquals(2, reads[0]); // Native transition followed by the queued read.
            LoginRead.afterLogin(socket, PacketFlow.SERVERBOUND);
            socket.runPendingTasks();
            LoginRead.afterLogin(socket, PacketFlow.CLIENTBOUND);
            protocol.set(ConnectionProtocol.PLAY);
            socket.runPendingTasks();
            protocol.set(ConnectionProtocol.LOGIN);
            LoginRead.afterLogin(socket, PacketFlow.CLIENTBOUND);
            socket.config().setAutoRead(false);
            socket.runPendingTasks();
            assertEquals(2, reads[0]);
        } finally {
            socket.finishAndReleaseAll();
        }
    }

    @Test void inlineLoginEnableDoesNotRearmAClosedOrUnrelatedChannel() {
        int[] reads = {0};
        var socket = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override public void read(ChannelHandlerContext context) { reads[0]++; }
        });
        try {
            var protocol = socket.attr(Connection.ATTRIBUTE_PROTOCOL);
            protocol.set(ConnectionProtocol.LOGIN);
            reads[0] = 0;
            LoginRead.afterLogin(socket, PacketFlow.CLIENTBOUND);
            assertEquals(0, reads[0]);
            socket.runPendingTasks();
            assertEquals(1, reads[0]);
            protocol.set(ConnectionProtocol.HANDSHAKING);
            LoginRead.afterLogin(socket, PacketFlow.CLIENTBOUND);
            socket.runPendingTasks();
            assertEquals(1, reads[0]);
            protocol.set(ConnectionProtocol.LOGIN);
            socket.close();
            LoginRead.afterLogin(socket, PacketFlow.CLIENTBOUND);
            socket.runPendingTasks();
            assertEquals(1, reads[0]);
        } finally {
            socket.finishAndReleaseAll();
        }
    }
}
