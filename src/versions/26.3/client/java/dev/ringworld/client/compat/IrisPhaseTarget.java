package dev.ringworld.client.compat;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.ringworld.client.RingShaderSupport;
import dev.ringworld.client.render.RingSkyView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.List;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ShaderKey;

/** Iris 1.12 backports the attachment plan to 26.3. Keep the 1.11 compile ABI. */
public final class IrisPhaseTarget {
    private static WeakReference<IrisRenderingPipeline> lastLit = new WeakReference<>(null);
    private static boolean reported;
    private static Access access;
    private static boolean unsupported;

    private IrisPhaseTarget() {}

    public static boolean canDefer() {
        var view = RingSkyView.current();
        return !unsupported && RingShaderSupport.enabled() && view != null && view.primary() && view.world() != null
                && Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipeline
                && pipeline.isBeforeTranslucent;
    }

    /** Keep full terrain until this pipeline has drawn to a real lit target. */
    public static boolean hasLitTarget() {
        var owner = lastLit.get();
        return owner != null && owner == Iris.getPipelineManager().getPipelineNullable();
    }

    public static GpuTextureView litColor(GpuTextureView fallback) {
        if (unsupported || !(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipeline)) return fallback;
        try {
            if (access == null) access = Access.create();
            var view = access.scene(pipeline);
            if (view != null) {
                if (lastLit.get() != pipeline) lastLit = new WeakReference<>(pipeline);
                if (!reported) {
                    reported = true;
                    com.mojang.logging.LogUtils.getLogger().info("Drawing RingWorld Atlas into the lit terrain target");
                }
                return view;
            }
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            if (access == null) unsupported = true;
            if (!reported) {
                reported = true;
                com.mojang.logging.LogUtils.getLogger().warn("Could not obtain the Iris lit target", e);
            }
        }
        lastLit.clear();
        return fallback;
    }

    /** Public methods only. Cache their signatures, never a pack's live framebuffer or output index. */
    private record Access(Object phase, Method shader, Method name, Method targets, Method plan,
                          Method program, Method count, Method attachment, Method framebuffer, Method colors) {
        static Access create() throws ReflectiveOperationException {
            var pipeline = IrisRenderingPipeline.class;
            var shader = pipeline.getMethod("getShaderMap").getReturnType().getMethod("getShader", ShaderKey.class);
            var targets = pipeline.getMethod("getWorldTargets");
            var type = targets.getReturnType();
            var phase = Class.forName(type.getName() + "$Phase", false, type.getClassLoader());
            var plan = type.getMethod("getAttachmentPlan", phase, String.class);
            var program = plan.getReturnType().getMethod("program", String.class);
            var framebuffer = type.getMethod("getFramebuffer", phase, String.class);
            return new Access(phase.getField("TRANSLUCENT").get(null), shader,
                    shader.getReturnType().getMethod("getName"), targets, plan, program,
                    program.getReturnType().getMethod("attachmentCount"),
                    program.getReturnType().getMethod("attachment", int.class), framebuffer,
                    framebuffer.getReturnType().getMethod("getColorViews"));
        }

        GpuTextureView scene(IrisRenderingPipeline pipeline) throws ReflectiveOperationException {
            var terrain = shader.invoke(pipeline.getShaderMap(), ShaderKey.TERRAIN_TRANSLUCENT);
            if (terrain == null) return null;
            var key = name.invoke(terrain);
            var world = targets.invoke(pipeline);
            if (world == null) return null;
            var layout = plan.invoke(world, phase, key);
            if (layout == null) return null;
            var output = program.invoke(layout, key);
            if (output == null || (int)count.invoke(output) <= 0) return null;
            int index = (int)attachment.invoke(output, 0);
            var target = framebuffer.invoke(world, phase, key);
            if (target == null) return null;
            var views = colors.invoke(target);
            return views instanceof List<?> list && index >= 0 && index < list.size()
                    && list.get(index) instanceof GpuTextureView view ? view : null;
        }
    }
}
