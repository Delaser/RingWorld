package dev.ringworld.client.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.opengl.GlTexture;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** 26.1 GPU ABI calls isolated from the shared surface/atlas implementation. */
public final class RingSurfaceGpu {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("ringworld", "pipeline/textured_ring_surface"))
            .withVertexShader(Identifier.fromNamespaceAndPath("ringworld", "core/ring_surface"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("ringworld", "core/ring_surface"))
            .withSampler("Sampler1").withSampler("Sampler2").withSampler("Sampler3")
            .withUniform("Fog", UniformType.UNIFORM_BUFFER).withUniform("Globals", UniformType.UNIFORM_BUFFER)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withCull(false)
            .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.TRIANGLES).build();

    private RingSurfaceGpu() { }
    public static RenderPipeline pipeline() { return PIPELINE; }
    public static float farBackgroundDepth() { return 0.9999F; }

    static BufferBuilder triangleBuilder(ByteBufferBuilder allocator, VertexFormat format) {
        return new BufferBuilder(allocator, VertexFormat.Mode.TRIANGLES, format);
    }

    record MeshPage(GpuBuffer buffer, GpuBuffer indices) implements AutoCloseable {
        @Override public void close() {
            try { buffer.close(); } finally { if (indices != null) indices.close(); }
        }
    }

    static MeshPage uploadPage(ByteBuffer data, ByteBuffer indices) {
        var device = RenderSystem.getDevice();
        var vertices = device.createBuffer(() -> "RingWorld surface vertices", GpuBuffer.USAGE_VERTEX, data);
        try {
            return new MeshPage(vertices, indices == null ? null : device.createBuffer(
                    () -> "RingWorld surface indices", GpuBuffer.USAGE_INDEX, indices));
        } catch (RuntimeException | Error ex) {
            vertices.close();
            throw ex;
        }
    }

    public static GpuTexture createSurfaceTexture(int width, int height, int mipLevels) {
        return RenderSystem.getDevice().createTexture("RingWorld canonical surface atlas",
                GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8,
                width, height, 1, mipLevels);
    }

    static boolean copySurfaceTexture(GpuTexture source, GpuTexture target, int levels) {
        if (source instanceof GlTexture from && target instanceof GlTexture to) {
            return RingSurfaceGlCopy.copy(from.glId(), to.glId(), source.getWidth(0), source.getHeight(0), levels);
        }
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        for (int mip = 0; mip < levels; mip++) {
            encoder.copyTextureToTexture(source, target, mip, 0, 0, 0, 0, source.getWidth(mip), source.getHeight(mip));
        }
        return true;
    }

    public static int uploadRows(GpuTexture target, NativeImage[] levels,
                                 dev.ringworld.world.RingSurfaceRowUpdates.Cursor cursor, int budget) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        int texels = cursor.transferPatches(budget, (mip, x, y, width, height) -> {
            NativeImage image = levels[mip];
            encoder.writeToTexture(target, image, mip, 0, x, y, width, height, x, y);
        });
        return texels;
    }

    public static boolean useDeferredAtlas(Minecraft client, RenderTarget target) {
        return target == dev.ringworld.client.RingMinecraftClientAccess.mainRenderTarget(client)
                && target.getColorTexture() instanceof GlTexture
                && dev.ringworld.client.RingShaderSupport.useDeferredAtlas();
    }

    public static void draw(Minecraft client, RenderTarget target, RingSurfaceBuffers mesh, java.util.BitSet hidden, int vertexCount, int[] offsets, int first, int end,
                            GpuTextureView current, GpuTextureView previous, GpuTextureView walls, GpuBufferSlice transforms, GpuBuffer alternateUniforms, boolean deferred, RingVoxelWindow.Draw voxels) {
        if (deferred) {
            dev.ringworld.client.compat.IrisAtlasTarget.schedule(() ->
                    drawNow(client, target, mesh, hidden, vertexCount, offsets, first, end,
                            current, previous, walls, transforms, alternateUniforms, voxels));
            return;
        }
        drawNow(client, target, mesh, hidden, vertexCount, offsets, first, end, current, previous, walls, transforms, alternateUniforms, voxels);
    }

    private static void drawNow(Minecraft client, RenderTarget target, RingSurfaceBuffers mesh, java.util.BitSet hidden, int vertexCount, int[] offsets, int first, int end,
                            GpuTextureView current, GpuTextureView previous, GpuTextureView walls, GpuBufferSlice transforms, GpuBuffer alternateUniforms, RingVoxelWindow.Draw voxels) {
        GpuTextureView color = target.getColorTextureView();
        GpuTextureView depth = target.getDepthTextureView();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "RingWorld textured surface", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
            pass.setPipeline(PIPELINE); RenderSystem.bindDefaultUniforms(pass); pass.setUniform("DynamicTransforms", transforms);
            if (alternateUniforms != null) pass.setUniform(RingShaderContract.UNIFORM, alternateUniforms);
            pass.bindTexture("Sampler0", current, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            pass.bindTexture("Sampler1", previous, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            pass.bindTexture("Sampler2", client.gameRenderer.levelLightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.bindTexture("Sampler3", walls, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            long original = target == dev.ringworld.client.RingMinecraftClientAccess.mainRenderTarget(client)
                    && target.getColorTexture() instanceof GlTexture gl
                    ? dev.ringworld.client.RingShaderSupport.bindAtlas(gl.glId()) : 0;
            try {
                if (voxels != null) {
                    int stop = offsets == null ? vertexCount : offsets[0];
                    if (voxels.first() < voxels.end()) {
                        drawRange(pass, mesh, hidden, 0, voxels.first());
                        drawRange(pass, mesh, hidden, voxels.end(), stop);
                    } else {
                        drawRange(pass, mesh, hidden, voxels.end(), voxels.first());
                        drawRange(pass, mesh, hidden, voxels.groundEnd(), stop);
                    }
                    pass.setIndexBuffer(voxels.indices().buffer, VertexFormat.IndexType.SHORT);
                    for (var tile : voxels.tiles()) {
                        drawVoxels(pass, tile.mesh(), tile.hidden());
                    }
                } else if (offsets == null || first == end) {
                    drawRange(pass, mesh, hidden, 0, vertexCount);
                } else if (first < end) {
                    drawRange(pass, mesh, hidden, 0, offsets[0]);
                    drawRange(pass, mesh, hidden, offsets[first], offsets[end]);
                } else {
                    drawRange(pass, mesh, hidden, 0, offsets[end]);
                    drawRange(pass, mesh, hidden, offsets[first], vertexCount);
                }
            } finally {
                dev.ringworld.client.RingShaderSupport.restoreAtlas(original);
            }
        }
    }

    /** One immutable quad index pattern for the whole window, owned by its render thread. */
    static final class VoxelIndices implements AutoCloseable {
        private final GpuBuffer buffer;
        VoxelIndices() {
            int count = RingSurfacePackedMesh.VOXEL_PAGE;
            var bytes = org.lwjgl.system.MemoryUtil.memAlloc(count * 2).order(java.nio.ByteOrder.nativeOrder());
            try {
                for (int i = 0; i < count / 6 * 4; i += 4) {
                    bytes.putShort((short)i).putShort((short)(i + 1)).putShort((short)(i + 2))
                            .putShort((short)i).putShort((short)(i + 2)).putShort((short)(i + 3));
                }
                buffer = RenderSystem.getDevice().createBuffer(() -> "RingWorld shared quad indices",
                        GpuBuffer.USAGE_INDEX, bytes.flip());
            } finally { org.lwjgl.system.MemoryUtil.memFree(bytes); }
        }
        @Override public void close() { buffer.close(); }
    }

    private static void drawVoxels(RenderPass pass, RingSurfaceBuffers mesh, java.util.BitSet hidden) {
        int group = RingSurfacePackedMesh.VOXEL_GROUP;
        int size = RingSurfacePackedMesh.VOXEL_PAGE;
        int end = mesh.layout.vertexCount();
        for (int at = 0; at < end;) {
            if (hidden != null && hidden.get(at / group)) {
                at = group * hidden.nextClearBit(at / group);
                continue;
            }
            int local = at % size;
            int stop = Math.min(end, at + size - local);
            int next = hidden == null ? -1 : hidden.nextSetBit(at / group);
            if (next >= 0) stop = Math.min(stop, next * group);
            var page = mesh.pages[at / size];
            pass.setVertexBuffer(0, page.buffer());
            pass.drawIndexed(0, local, stop - at, 1);
            at = stop;
        }
    }

    static org.joml.Matrix4fc projection(Minecraft client) {
        return client.gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.projectionMatrix;
    }

    private static void drawRange(RenderPass pass, RingSurfaceBuffers mesh, java.util.BitSet hidden, int first, int end) {
        while (first < end) {
            first = RingSurfacePageBounds.nextVisible(hidden, first);
            if (first >= end) break;
            int count = RingSurfacePageBounds.visibleCount(hidden, first, end);
            int local = first % RingSurfaceBuffers.PAGE_VERTICES;
            int index = first / RingSurfaceBuffers.PAGE_VERTICES;
            var page = mesh.pages[index];
            pass.setVertexBuffer(0, page.buffer());
            if (page.indices() == null) {
                pass.draw(local, count);
            } else {
                pass.setIndexBuffer(page.indices(), VertexFormat.IndexType.SHORT);
                pass.drawIndexed(0, local, count, 1);
            }
            first += count;
        }
    }

    public static void writeBuffer(GpuBufferSlice target, ByteBuffer data) {
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(target, data);
    }
}
