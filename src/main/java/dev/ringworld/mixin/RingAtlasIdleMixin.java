package dev.ringworld.mixin;

import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class RingAtlasIdleMixin {
    @Shadow private boolean waitingForNextTick;

    @Inject(method = "waitForTasks", at = @At("HEAD"))
    private void ringworld$consumeReadyWhileIdle(CallbackInfo ci) {
        // Vanilla has polled all tasks and will calculate the remaining park time after this hook.
        if (waitingForNextTick && ((BlockableEventLoopAccessor) (Object) this).ringworld$blockingDepth() == 1) {
            RingAtlasPregenerationService.consumeWhileIdle((MinecraftServer) (Object) this);
        }
    }
}
