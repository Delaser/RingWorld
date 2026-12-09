package dev.ringworld.client.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import dev.ringworld.client.render.RingSurfaceGpu;
import java.util.stream.Stream;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderPipelines.class)
abstract class RingStaticPipelinesMixin {
    @Inject(method = "staticPipelinesToPrecompile", at = @At("RETURN"), cancellable = true)
    private static void ringworld$includeAtlas(CallbackInfoReturnable<Stream<PipelineCache.Key>> ci) {
        if (RingSurfaceGpu.usesVanillaPrecompile()) {
            ci.setReturnValue(Stream.concat(ci.getReturnValue(),
                    Stream.of(new PipelineCache.Key(RingSurfaceGpu.pipeline(), RenderPassLayouts.COLOR_DEPTH.subpass(0)))));
        }
    }
}
