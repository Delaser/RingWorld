package dev.ringworld.client.compat;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL30.*;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ringworld.client.render.RingSkyView;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.targets.WorldRenderTargets;
import dev.ringworld.client.mixin.compat.IrisPackTargetAccess;

import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ShaderKey;

/**
 * Draws the already shaded Atlas into the pack’s lit scene before translucent terrain.
 */
public final class IrisAtlasTarget {

    private static boolean reported;

    private IrisAtlasTarget() {}

    public static boolean active() {
        return Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline;
    }

    public static String activePackName() {
        return active() ? Iris.getCurrentPackName() : null;
    }

    private static GpuTextureView sceneColor(IrisRenderingPipeline iris, boolean lit) {
        var phase = lit ? WorldRenderTargets.Phase.TRANSLUCENT : WorldRenderTargets.Phase.OPAQUE;
        var program = iris.getShaderMap().getShader(lit ? ShaderKey.TERRAIN_TRANSLUCENT : ShaderKey.MOVING_BLOCK);
        if (!(program instanceof IrisPackTargetAccess access) || access.ringworld$drawBuffers().length == 0) return null;
        var targets = iris.getWorldTargets();
        var plan = targets.getAttachmentPlan(phase, program.getName());
        int output = plan.program(program.getName()).attachment(0);
        var colors = targets.getFramebuffer(phase, program.getName()).getColorViews();
        return output >= 0 && output < colors.size() ? colors.get(output) : null;
    }

    private static Runnable pending;
    private static IrisRenderingPipeline owner;
    private static boolean drawingLit;

    public static boolean canDefer() {
        // In 26.4 prepare precedes the render-time sky binding. The caller has
        // already selected the primary target. Resolve attachments at draw time.
        return !drawingLit && active();
    }

    public static void schedule(Runnable draw) {
        // The original sky projection and transform slice belong to this frame.
        var view = RingSkyView.current();
        if (view == null || !view.primary() || view.world() == null || drawingLit ||
                !(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline iris)
                || !iris.isBeforeTranslucent) return;
        owner = iris;
        var projection = RenderSystem.getProjectionMatrixBuffer();
        var type = RenderSystem.getProjectionType();
        pending = () -> {
            var previousProjection = RenderSystem.getProjectionMatrixBuffer();
            var previousType = RenderSystem.getProjectionType();
            RenderSystem.setProjectionMatrix(projection, type);
            try {
                draw.run();
            } finally {
                RenderSystem.setProjectionMatrix(previousProjection, previousType);
            }
        };
    }

    public static void clear(Object pipeline) {
        if (pipeline == owner) {
            pending = null;
            owner = null;
        }
    }

    public static void drawLit(Object pipeline) {
        if (pipeline != owner || pending == null) return;
        var draw = pending;
        clear(pipeline);
        drawingLit = true;
        try {
            draw.run();
        } finally {
            drawingLit = false;
        }
    }

    public static GpuTextureView colorView(GpuTextureView fallback) {
        if (!(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline iris)) return fallback;
        var view = RingSkyView.current();
        if (!drawingLit && (view == null || !view.primary() || view.world() == null || !iris.isBeforeTranslucent)) return fallback;
        var color = sceneColor(iris, drawingLit);
        if (drawingLit && color != null && !reported) {
            reported = true;
            com.mojang.logging.LogUtils.getLogger().info("Drawing RingWorld Atlas into the lit terrain target");
        }
        return color == null ? fallback : color;
    }
}
