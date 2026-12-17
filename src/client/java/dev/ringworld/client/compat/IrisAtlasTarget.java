package dev.ringworld.client.compat;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.*;
import static org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL30.*;

/** One primary 1.21.1 level view schedules a draw between pack lighting and translucents. */
public final class IrisAtlasTarget {
    private static Pending pending;
    private static boolean reported;
    private record Pending(IrisRenderingPipeline pipeline, ClientLevel world, Matrix4f projection,
                           VertexSorting sorting, Runnable draw) { }

    private IrisAtlasTarget() { }
    public static boolean active() { return Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline; }
    public static String activePackName() { return active() ? Iris.getCurrentPackName() : null; }
    public static boolean shadowView() { return ShadowRenderingState.areShadowsCurrentlyBeingRendered(); }

    private static GlFramebuffer lit(IrisRenderingPipeline pipeline) {
        var terrain = pipeline.getSodiumPrograms();
        return terrain == null ? null : terrain.getFramebuffer(DefaultTerrainRenderPasses.TRANSLUCENT);
    }

    public static boolean schedule(Runnable draw) {
        if (shadowView() || !(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipeline)
                || !pipeline.isBeforeTranslucent) return false;
        var target = lit(pipeline);
        if (target == null || target.getColorAttachment(0) == 0) return false;
        pending = new Pending(pipeline, Minecraft.getInstance().level, new Matrix4f(RenderSystem.getProjectionMatrix()),
                RenderSystem.getVertexSorting(), draw);
        return true;
    }

    public static void clear(Object pipeline) {
        if (pending != null && pending.pipeline == pipeline) pending = null;
    }

    public static void drawLit(Object pipeline) {
        Pending view = pending;
        if (view == null || pipeline != view.pipeline) return;
        pending = null;
        if (view.world == null || view.world != Minecraft.getInstance().level || shadowView()) return;
        var target = lit(view.pipeline);
        if (target == null || target.getColorAttachment(0) == 0) return;
        int original = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        int scratch = glGenFramebuffers();
        try {
            // Borrow only colour output zero and the pack's depth image. Leave its MRT
            // routing, framebuffer attachment list and read binding alone.
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.getId());
            if (glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL_TEXTURE) return;
            int depth = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, scratch);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, target.getColorAttachment(0), 0);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) return;
            try (DrawState saved = new DrawState()) {
                RenderSystem.setProjectionMatrix(view.projection, view.sorting);
                RenderSystem.depthFunc(GL_LEQUAL);
                // The raw GL bind above bypasses Minecraft's RenderTarget notifications.
                // Tell Iris this is a private draw target while applying our own shaders.
                // Otherwise Iris can mask all writes or redirect them to its default FBO.
                boolean mainBound = view.pipeline.shouldOverrideShaders();
                if (mainBound) view.pipeline.setIsMainBound(false);
                try {
                    view.draw.run();
                } finally {
                    if (mainBound) view.pipeline.setIsMainBound(true);
                }
            }
            if (!reported) {
                reported = true;
                dev.ringworld.RingWorldMod.LOGGER.info("RingWorld Atlas drew into the Iris lit terrain target");
            }
        } finally {
            RenderSystem.setProjectionMatrix(projection, sorting);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, original);
            glDeleteFramebuffers(scratch);
        }
    }

    /** Restore the pack's bindings as well as Minecraft's deferred shader texture slots. */
    private static final class DrawState implements AutoCloseable {
        private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int activeUnit = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int program = glGetInteger(GL_CURRENT_PROGRAM);
        private final int depthFunction = glGetInteger(GL_DEPTH_FUNC);
        private final boolean depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final boolean depth = glIsEnabled(GL_DEPTH_TEST);
        private final boolean blend = glIsEnabled(GL_BLEND);
        private final boolean cull = glIsEnabled(GL_CULL_FACE);
        private final int sourceRgb = glGetInteger(GL_BLEND_SRC_RGB), sourceAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
        private final int destRgb = glGetInteger(GL_BLEND_DST_RGB), destAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        private final float[] color = RenderSystem.getShaderColor().clone();
        private final net.minecraft.client.renderer.ShaderInstance shader = RenderSystem.getShader();
        private final int[] textures = new int[4], shaderTextures = new int[4];

        DrawState() {
            for (int slot = 0; slot < textures.length; slot++) {
                RenderSystem.activeTexture(GL_TEXTURE0 + slot);
                textures[slot] = glGetInteger(GL_TEXTURE_BINDING_2D);
                shaderTextures[slot] = RenderSystem.getShaderTexture(slot);
            }
            // Staged texture uploads bind whichever unit is active. Confine them to slot zero.
            RenderSystem.activeTexture(GL_TEXTURE0);
        }

        @Override public void close() {
            for (int slot = 0; slot < textures.length; slot++) {
                RenderSystem.activeTexture(GL_TEXTURE0 + slot);
                RenderSystem.bindTexture(textures[slot]);
                RenderSystem.setShaderTexture(slot, shaderTextures[slot]);
            }
            RenderSystem.activeTexture(activeUnit);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.setShader(() -> shader);
            GlStateManager._glUseProgram(program);
            com.mojang.blaze3d.vertex.BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            RenderSystem.depthFunc(depthFunction);
            RenderSystem.depthMask(depthWrite);
            RenderSystem.blendFuncSeparate(sourceRgb, destRgb, sourceAlpha, destAlpha);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        }
    }
}
