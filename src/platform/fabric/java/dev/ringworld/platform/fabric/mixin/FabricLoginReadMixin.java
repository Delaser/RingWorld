package dev.ringworld.platform.fabric.mixin;

import dev.ringworld.net.LoginRead;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
abstract class FabricLoginReadMixin {
    @Shadow private io.netty.channel.Channel channel;

    @Inject(method = "setProtocol", at = @At("RETURN"))
    private void ringworld$afterProtocol(ConnectionProtocol protocol, CallbackInfo ci) {
        if (protocol != ConnectionProtocol.LOGIN) return;
        Connection connection = (Connection) (Object) this;
        if (channel instanceof io.netty.channel.socket.SocketChannel socket) {
            LoginRead.afterLogin(socket, connection.getReceiving());
        }
    }
}
