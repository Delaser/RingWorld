package dev.ringworld.platform.neoforge;

import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

final class RingNeoForgePipelines {
    private RingNeoForgePipelines() {}

    static void register(RegisterRenderPipelinesEvent event) {
        event.registerStaticPipeline(RingSurfaceTextureRenderer.pipeline(), net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH);
    }
}
