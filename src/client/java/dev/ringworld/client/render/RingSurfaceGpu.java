package dev.ringworld.client.render;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import dev.ringworld.world.RingSurfaceMesh;
import dev.ringworld.world.RingSurfaceMeshBytes;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

/** Minecraft 1.20.1 OpenGL vertex-buffer adapter for the shared CPU surface mesh. */
final class RingSurfaceGpu {
    private RingSurfaceGpu() { }

    /** Native bytes are prepared on the serial worker; no GL calls occur here. */
    static PackedMesh packMesh(RingSurfaceMesh.Mesh mesh, int vertexArgb) {
        int count = mesh.vertexCount();
        int stride = DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize();
        if (stride != 24) throw new IllegalStateException("Unexpected POSITION_TEX_COLOR stride " + stride);
        ByteBuffer bytes = MemoryUtil.memAlloc(Math.multiplyExact(count, stride));
        try {
            mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
                private int sideColor = -1;
                private int drop;
                @Override public void underlayDrop(int blocks) { drop = blocks; }
                private float intrinsicX, intrinsicY, intrinsicZ;
                private boolean intrinsicReady;
                @Override public void sideColor(int rgb) { sideColor = rgb; }
                @Override public void intrinsic(float x, float y, float z) {
                    intrinsicX = x; intrinsicY = y; intrinsicZ = z;
                    intrinsicReady = true;
                }
                @Override public void vertex(float x, float y, float z, float u, float v) {
                    if (!intrinsicReady) throw new IllegalStateException("surface vertex lacks intrinsic coordinates");
                    intrinsicReady = false;
                    int color = sideColor < 0 ? vertexArgb : 0xFF000000 | sideColor;
                    bytes.putFloat(intrinsicX).putFloat(intrinsicY).putFloat(intrinsicZ);
                    bytes.putFloat(u).putFloat(v);
                    bytes.put((byte)(color >>> 16)).put((byte)(color >>> 8)).put((byte)color).put((byte)(255 - drop));
                    drop = 0;
                }
            });
            if (bytes.hasRemaining()) throw new IllegalStateException("Surface mesh emitted too few vertices");
            bytes.flip();
            return new PackedMesh(bytes, count);
        } catch (RuntimeException | Error failure) {
            MemoryUtil.memFree(bytes);
            throw failure;
        }
    }

    /** The target VAO has three attributes and draws unindexed triangles. */
    static Upload beginUpload(PackedMesh packed) {
        RenderSystem.assertOnRenderThread();
        var replacement = new GpuMesh(packed.vertexCount);
        try {
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(replacement.vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, replacement.vbo);
            DefaultVertexFormat.POSITION_TEX_COLOR.setupBufferState();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) packed.bytes.remaining(), GL15.GL_STATIC_DRAW);
            return new Upload(replacement, replacement.vbo, packed.bytes.asReadOnlyBuffer());
        } catch (RuntimeException | Error failure) {
            replacement.close();
            throw failure;
        } finally {
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GlStateManager._glBindVertexArray(0);
        }
    }

    static final class GpuMesh implements AutoCloseable {
        private final int vertexCount;
        private final int vao = GlStateManager._glGenVertexArrays();
        private final int vbo = GlStateManager._glGenBuffers();

        private GpuMesh(int vertexCount) { this.vertexCount = vertexCount; }

        void draw(Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vao);
            try {
                for (int unit = 0; unit < 4; unit++) shader.setSampler("Sampler" + unit, RenderSystem.getShaderTexture(unit));
                shader.safeGetUniform("ModelViewMat").set(modelView);
                shader.safeGetUniform("ProjMat").set(projection);
                shader.safeGetUniform("ColorModulator").set(RenderSystem.getShaderColor());
                shader.safeGetUniform("FogColor").set(RenderSystem.getShaderFogColor());
                shader.apply();
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, vertexCount);
            } finally {
                shader.clear();
                GlStateManager._glBindVertexArray(0);
            }
        }

        @Override public void close() {
            GlStateManager._glDeleteBuffers(vbo);
            GlStateManager._glDeleteVertexArrays(vao);
        }
    }

    /** Never drawable until every byte has transferred; the previous matched surface stays active. */
    static final class Upload implements AutoCloseable {
        static final int BYTES_PER_RENDER_CALL = 8 * 1024 * 1024;
        private GpuMesh replacement;
        private final int bufferId;
        private ByteBuffer source;
        private int offset;

        private Upload(GpuMesh replacement, int bufferId, ByteBuffer source) {
            this.replacement = replacement;
            this.bufferId = bufferId;
            this.source = source;
        }

        boolean complete() { return source != null && !source.hasRemaining(); }

        void advance() {
            RenderSystem.assertOnRenderThread();
            if (replacement == null || source == null) throw new IllegalStateException("surface upload is closed");
            if (complete()) return;
            int length = Math.min(BYTES_PER_RENDER_CALL, source.remaining());
            ByteBuffer slice = source.slice();
            slice.limit(length);
            try {
                GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, bufferId);
                GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) offset, slice);
                source.position(source.position() + length);
                offset += length;
            } finally { GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0); }
        }

        GpuMesh take() {
            RenderSystem.assertOnRenderThread();
            if (!complete() || replacement == null) throw new IllegalStateException("surface upload is incomplete");
            GpuMesh ready = replacement;
            replacement = null;
            source = null;
            return ready;
        }

        @Override public void close() {
            RenderSystem.assertOnRenderThread();
            GpuMesh abandoned = replacement;
            replacement = null;
            source = null;
            if (abandoned != null) abandoned.close();
        }
    }

    static final class PackedMesh implements AutoCloseable {
        private ByteBuffer bytes;
        private final int vertexCount;
        private final RingSurfaceMeshBytes identity;

        private PackedMesh(ByteBuffer bytes, int vertexCount) {
            this.bytes = bytes;
            this.vertexCount = vertexCount;
            identity = RingSurfaceMeshBytes.identify(bytes, vertexCount, DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }

        int vertexCount() { return vertexCount; }
        RingSurfaceMeshBytes identity() { return identity; }
        @Override public void close() {
            if (bytes != null) MemoryUtil.memFree(bytes);
            bytes = null;
        }
    }
}
