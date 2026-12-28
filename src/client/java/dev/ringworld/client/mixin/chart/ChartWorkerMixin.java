package dev.ringworld.client.mixin.chart;

import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SectionRenderDispatcher.class)
abstract class ChartWorkerMixin implements dev.ringworld.client.chart.ChartWorkers {
    @Unique private final java.util.concurrent.atomic.AtomicInteger ringworld$active =
            new java.util.concurrent.atomic.AtomicInteger();
    @Shadow public abstract boolean isQueueEmpty();
    @Unique private int ringworld$capacity;
    @Shadow public abstract int getFreeBufferCount();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ringworld$capacity(CallbackInfo ci) {
        ringworld$capacity = getFreeBufferCount();
    }


    // An empty queue does not mean the last worker has finished reading its
    // old 3x3x3 region. A worker enters before polling and exits after using it.
    @Inject(method = "runTask", at = @At("HEAD"))
    private void ringworld$enter(CallbackInfo ci) {
        ringworld$active.incrementAndGet();
    }

    @Inject(method = "runTask", at = @At("RETURN"))
    private void ringworld$leave(CallbackInfo ci) {
        ringworld$active.decrementAndGet();
    }

    @Override
    public boolean ringworld$idle() {
        return isQueueEmpty() && ringworld$active.get() == 0
                && getFreeBufferCount() == ringworld$capacity;
    }
}
