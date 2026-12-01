package dev.ringworld.mixin;

import dev.ringworld.server.RingServerIdleObserver;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockableEventLoop.class)
abstract class ServerIdleWaitMixin {
    @Inject(method = "waitForTasks", at = @At("HEAD"))
    private void ringworld$beforePark(CallbackInfo ci) {
        if ((Object) this instanceof RingServerIdleObserver server) server.ringworld$enterIdle();
    }

    @Inject(method = "waitForTasks", at = @At("RETURN"))
    private void ringworld$afterPark(CallbackInfo ci) {
        if ((Object) this instanceof RingServerIdleObserver server) server.ringworld$leaveIdle();
    }
}
