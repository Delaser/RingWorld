package dev.ringworld.client.render;

import dev.ringworld.client.compat.IrisPhaseTarget;
import dev.ringworld.client.compat.IrisProgramLayout;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** 26.3 GPU ABI calls isolated from the shared surface/atlas implementation. */
public final class RingSurfaceGpu {
    private static final RenderPipeline PIPELINE = createPipeline(GpuFormat.RGBA8_UNORM);
    private static final java.util.EnumMap<GpuFormat, RenderPipeline> LIT_PIPELINES =
            new java.util.EnumMap<>(GpuFormat.class);

    // In 26.3 the color format belongs to the pipeline itself. A pack can use
    // an HDR scene target and select a different format after a reload.
    static RenderPipeline pipelineFor(GpuFormat format) {
        return format == GpuFormat.RGBA8_UNORM ? PIPELINE
                : LIT_PIPELINES.computeIfAbsent(format, RingSurfaceGpu::createPipeline);
    }

    private static RenderPipeline createPipeline(GpuFormat format) {
        String location = "pipeline/textured_ring_surface";
        if (format != GpuFormat.RGBA8_UNORM) location += "_" + format.name().toLowerCase(java.util.Locale.ROOT);
        return RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath("ringworld", location))
                .withVertexShader(Identifier.fromNamespaceAndPath("ringworld", "core/ring_surface"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("ringworld", "core/ring_surface"))
                .withShaderDefine("RINGWORLD_REVERSED_DEPTH")
                // MATRICES_PROJECTION already contains DynamicTransforms as well
                // as Projection. Adding DYNAMIC_TRANSFORMS duplicates that name.
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                .withBindGroupLayout(com.mojang.renderpearl.api.pipeline.BindGroupLayout.builder().withUniform("Sampler3", com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER).build())
                .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT),
                        format, ColorTargetState.WRITE_ALL)).withCull(false)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build();
    }

    private static final boolean PHASE_TARGET = IrisProgramLayout.mapped(RingSurfaceGpu.class.getClassLoader());

    private RingSurfaceGpu() { }
    public static RenderPipeline pipeline() { return PIPELINE; }
    /** Reversed far clip boundary; Metal/Vulkan and OpenGL can use different NDC ranges. */
    public static float farBackgroundDepth() {
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 0.0001F : -0.9999F;
    }
    static BufferBuilder triangleBuilder(ByteBufferBuilder allocator, VertexFormat format) {
        return new BufferBuilder(allocator, PrimitiveTopology.TRIANGLES, format);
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
                GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, mipLevels);
    }
    static boolean copySurfaceTexture(GpuTexture source, GpuTexture target, int levels) {
        if (source instanceof GlTexture from && target instanceof GlTexture to) {
            return RingSurfaceGlCopy.copy(from.glId(), to.glId(), source.getWidth(0), source.getHeight(0), levels);
        }
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        for (int mip = 0; mip < levels; mip++) {
            encoder.copyTextureToTexture(source, target, mip, 0, 0, 0, 0, source.getWidth(mip), source.getHeight(mip));
        }
        encoder.submit();
        return true;
    }

    public static int uploadRows(GpuTexture target, NativeImage[] levels,
                                 dev.ringworld.world.RingSurfaceRowUpdates.Cursor cursor, int budget) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        int texels = cursor.transferPatches(budget, (mip, x, y, width, height) -> {
            NativeImage image = levels[mip];
            var bytes = cursor.pixels(image.getPixelBytes(), image.getWidth() * Integer.BYTES, x, y, width, height);
            encoder.writeToTexture(target, bytes, mip, 0, x, y, width, height);
        });
        encoder.submit();
        return texels;
    }

    public static boolean useDeferredAtlas(Minecraft client, RenderTarget target) {
        return target == dev.ringworld.client.RingMinecraftClientAccess.mainRenderTarget(client)
                && (PHASE_TARGET ? IrisPhaseTarget.canDefer()
                : target.getColorTexture() instanceof GlTexture && dev.ringworld.client.RingShaderSupport.useDeferredAtlas());
    }

    public static void draw(Minecraft client, RenderTarget target, RingSurfaceBuffers mesh, java.util.BitSet hidden, int vertexCount, int[] offsets, int first, int end,
                            GpuTextureView current, GpuTextureView previous, GpuTextureView walls, GpuBufferSlice transforms, GpuBuffer alternateUniforms, boolean deferred, RingVoxelWindow.Draw voxels) {
        if (deferred) {
            dev.ringworld.client.compat.IrisAtlasTarget.schedule(() ->
                    drawNow(true, client, target, mesh, hidden, vertexCount, offsets, first, end,
                            current, previous, walls, transforms, alternateUniforms, voxels));
            return;
        }
        drawNow(false, client, target, mesh, hidden, vertexCount, offsets, first, end, current, previous, walls, transforms, alternateUniforms, voxels);
    }

    private static void drawNow(boolean deferred, Minecraft client, RenderTarget target, RingSurfaceBuffers mesh, java.util.BitSet hidden, int vertexCount, int[] offsets, int first, int end,
                            GpuTextureView current, GpuTextureView previous, GpuTextureView walls, GpuBufferSlice transforms, GpuBuffer alternateUniforms, RingVoxelWindow.Draw voxels) {
        GpuTextureView color = target.getColorTextureView();
        if (deferred && PHASE_TARGET) color = IrisPhaseTarget.litColor(color);
        GpuTextureView depth = target.getDepthTextureView();
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (RenderPass pass = encoder.createRenderPass(() -> "RingWorld textured surface", color, Optional.empty(), depth, OptionalDouble.empty())) {
            RenderPipeline pipeline = deferred && PHASE_TARGET ? pipelineFor(color.texture().getFormat()) : PIPELINE;
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            if (alternateUniforms != null) pass.setUniform(RingShaderContract.UNIFORM, alternateUniforms);
            pass.setUniform("Sampler0", current, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            pass.setUniform("Sampler1", previous, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            pass.setUniform("Sampler2", client.gameRenderer.levelLightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("Sampler3", walls, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            long original = !PHASE_TARGET && target == dev.ringworld.client.RingMinecraftClientAccess.mainRenderTarget(client)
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
                    pass.setIndexBuffer(voxels.indices().buffer, IndexType.SHORT);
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
        encoder.submit();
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
            pass.setVertexBuffer(0, page.buffer().slice());
            pass.drawIndexed(stop - at, 1, local, 0, 0);
            at = stop;
        }
    }

    static org.joml.Matrix4fc projection(Minecraft client) {
        return client.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.projectionMatrix;
    }

    private static void drawRange(RenderPass pass, RingSurfaceBuffers mesh, java.util.BitSet hidden, int first, int end) {
        while (first < end) {
            first = RingSurfacePageBounds.nextVisible(hidden, first);
            if (first >= end) break;
            int count = RingSurfacePageBounds.visibleCount(hidden, first, end);
            int local = first % RingSurfaceBuffers.PAGE_VERTICES;
            int index = first / RingSurfaceBuffers.PAGE_VERTICES;
            var page = mesh.pages[index];
            pass.setVertexBuffer(0, page.buffer().slice());
            if (page.indices() == null) {
                pass.draw(count, 1, local, 0);
            } else {
                pass.setIndexBuffer(page.indices(), IndexType.SHORT);
                pass.drawIndexed(count, 1, local, 0, 0);
            }
            first += count;
        }
    }

    public static void writeBuffer(GpuBufferSlice target, ByteBuffer data) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder(); encoder.writeToBuffer(target, data); encoder.submit();
    }
}
