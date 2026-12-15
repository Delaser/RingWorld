package dev.ringworld.mixin;

import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class RingAtlasIdleMixin implements RingAtlasPregenerationService.IdleWindow {
    @Shadow protected long nextTickTime;
    @Unique private boolean ringworld$outerWait;
    @Unique private int ringworld$lastWaitTick = -1;

    @Inject(method = "waitUntilNextTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;managedBlock(Ljava/util/function/BooleanSupplier;)V"))
    private void ringworld$startWait(CallbackInfo ci) {
        int tick = ((MinecraftServer) (Object) this).getTickCount();
        // An integrated pause can repeat a wait without ticking the world.
        ringworld$outerWait = tick != ringworld$lastWaitTick;
        ringworld$lastWaitTick = tick;
    }

    @Inject(method = "waitUntilNextTick", at = @At("RETURN"))
    private void ringworld$endWait(CallbackInfo ci) { ringworld$outerWait = false; }

    @Override public long ringworld$remainingNanos() {
        return ringworld$outerWait ? (nextTickTime - Util.getMillis() - 1L) * 1_000_000L : 0L;
    }
}
