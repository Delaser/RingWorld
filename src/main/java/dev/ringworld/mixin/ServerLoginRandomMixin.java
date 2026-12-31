package dev.ringworld.mixin;

import dev.ringworld.net.LoginRandomAccess;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 1.20.1 shares one non-thread-safe source between concurrent login constructors. */
@Mixin(ServerLoginPacketListenerImpl.class)
abstract class ServerLoginRandomMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/RandomSource;nextInt()I"), require = 1, allow = 1)
    private int ringworld$serializeSharedDraw(RandomSource source) {
        return LoginRandomAccess.next(source);
    }
}
