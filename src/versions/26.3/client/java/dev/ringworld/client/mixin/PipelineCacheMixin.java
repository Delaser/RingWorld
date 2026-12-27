package dev.ringworld.client.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import java.util.concurrent.Executor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Keeps shader compilation runnable while chunk builds occupy the shared pool. */
@Mixin(PipelineCache.class)
abstract class PipelineCacheMixin {
    @ModifyArg(method = "get", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/device/GpuDevice;compilePipeline(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/ShaderSource;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
            index = 2)
    private Executor ringworld$avoidChunkWorkerStarvation(Executor sharedWorker) {
        // Cache misses immediately join this future. Run the work on the waiting caller
        // so native shader includes do not re-enter Java on a dedicated cold worker.
        // This also avoids queueing behind chunk builds. Bulk precompilation stays async.
        return Runnable::run;
    }
}
