package dev.ringworld.platform.forge.mixin;

import dev.ringworld.platform.forge.ForgeLoginRead;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
abstract class ForgeLoginReadMixin {
    @Inject(method = "setProtocol", at = @At("RETURN"))
    private void ringworld$afterProtocol(ConnectionProtocol protocol, CallbackInfo ci) {
        if (protocol != ConnectionProtocol.LOGIN) return;
        Connection connection = (Connection) (Object) this;
        if (connection.channel() instanceof io.netty.channel.socket.SocketChannel socket) {
            ForgeLoginRead.afterLogin(socket, connection.getReceiving());
        }
    }
}
