package dev.ringworld.mixin;

import dev.ringworld.server.RingServerIdleObserver;
import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockableEventLoop.class)
abstract class ServerIdleWaitMixin {
    @Shadow private int blockingCount;

    @Inject(method = "waitForTasks", at = @At("HEAD"))
    private void ringworld$beforePark(CallbackInfo ci) {
        if (blockingCount == 1 && (Object) this instanceof MinecraftServer minecraft
                && minecraft instanceof RingAtlasPregenerationService.IdleWindow window
                && window.ringworld$remainingNanos() > 0) {
            RingAtlasPregenerationService.consumeWhileIdle(minecraft, window);
        }
        if ((Object) this instanceof RingServerIdleObserver server) server.ringworld$enterIdle();
    }

    @Inject(method = "waitForTasks", at = @At("RETURN"))
    private void ringworld$afterPark(CallbackInfo ci) {
        if ((Object) this instanceof RingServerIdleObserver server) server.ringworld$leaveIdle();
    }
}
