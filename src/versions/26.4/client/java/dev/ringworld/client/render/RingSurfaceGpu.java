package dev.ringworld.client.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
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
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ringworld.world.RingSurfaceMesh;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;

/** 26.4 GPU ABI calls isolated from the shared surface/atlas implementation. */
public final class RingSurfaceGpu {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("ringworld", "pipeline/textured_ring_surface"))
            .withVertexShader(Identifier.fromNamespaceAndPath("ringworld", "core/ring_surface"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("ringworld", "core/ring_surface"))
            .withShaderDefine("RINGWORLD_REVERSED_DEPTH")
            // MATRICES_PROJECTION already contains DynamicTransforms as well
            // as Projection. Adding DYNAMIC_TRANSFORMS duplicates that name.
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
            .withBindGroupLayout(com.mojang.renderpearl.api.pipeline.BindGroupLayout.builder().withUniform("Sampler3", com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withCull(false)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build();

    private static boolean vanillaPrecompile;
    public static void registerForVanillaPrecompile() { vanillaPrecompile = true; }
    public static boolean usesVanillaPrecompile() { return vanillaPrecompile; }

    private RingSurfaceGpu() { }
    public static RenderPipeline pipeline() { return PIPELINE; }
    /** Reversed far clip boundary; Metal/Vulkan and OpenGL can use different NDC ranges. */
    public static float farBackgroundDepth() {
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 0.0001F : -0.9999F;
    }
    /** CPU-only packing. The returned native storage belongs to the build job. */
    public static PackedMesh packMesh(RingSurfaceMesh.Mesh mesh, int vertexArgb) {
        VertexFormat format = DefaultVertexFormat.POSITION_TEX_COLOR;
        ByteBufferBuilder allocator = ByteBufferBuilder.exactlySized(
                Math.multiplyExact(mesh.packedVertexCount(), format.getVertexSize()));
        try {
            BufferBuilder builder = new BufferBuilder(allocator, PrimitiveTopology.TRIANGLES, format);
            mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
                private int color = vertexArgb;
                @Override public void sideColor(int rgb) { color = rgb < 0 ? vertexArgb : 0xFF000000 | rgb; }
                @Override public void vertex(float x, float y, float z, float u, float v) {
                    builder.addVertex(x, y, z).setUv(u, v).setColor(color);
                }
            });
            var data = builder.buildOrThrow();
            try {
                int[] unique = RingSurfacePageIndices.pack(data.vertexBuffer(), mesh.packedVertexCount(), format.getVertexSize());
                return new PackedMesh(allocator, data, mesh.packedVertexCount(), mesh.layerOffsets(), unique);
            } catch (RuntimeException | Error ex) {
                data.close();
                throw ex;
            }
        } catch (RuntimeException | Error exception) {
            allocator.close();
            throw exception;
        }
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

    public record PackedMesh(ByteBufferBuilder allocator, MeshData data,
                             int vertexCount, int[] layerOffsets, int[] uniqueCounts) implements AutoCloseable {
        @Override public void close() {
            try { data.close(); } finally { allocator.close(); }
        }
    }

    public static GpuTexture createSurfaceTexture(int width, int height, int mipLevels) {
        return RenderSystem.getDevice().createTexture("RingWorld canonical surface atlas",
                GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, mipLevels);
    }
    static boolean copySurfaceTexture(GpuTexture source, GpuTexture target, int levels) {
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

    // The lit attachment belongs to the pack. Its format can be HDR and
    // change on reload. Reuse the layout while both formats stay the same.
    private static RenderPassLayout litLayout;
    private static GpuFormat litColor, litDepth;

    private static RenderPassLayout litLayout(GpuTextureView color, GpuTextureView depth) {
        GpuFormat c = color.texture().getFormat();
        GpuFormat d = depth.texture().getFormat();
        if (litLayout == null || c != litColor || d != litDepth) {
            litLayout = RenderPassLayout.simple("RingWorld lit Atlas", c, d);
            litColor = c;
            litDepth = d;
        }
        return litLayout;
    }

    public static boolean useDeferredAtlas(Minecraft client, RenderTarget target) {
        return target == dev.ringworld.client.RingMinecraftClientAccess.mainRenderTarget(client)
                && dev.ringworld.client.RingShaderSupport.useDeferredAtlas();
    }

    public static java.util.function.Consumer<RenderPass> prepare(Minecraft client, RenderTarget target, RingSurfaceBuffers mesh, java.util.BitSet hidden, int vertexCount, int[] offsets, int first, int end,
                            GpuTextureView current, GpuTextureView previous, GpuTextureView walls, GpuBufferSlice transforms, GpuBuffer alternateUniforms, boolean deferred) {
        java.util.function.Consumer<RenderPass> draw = pass -> {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE, pass.activeSubpass())); RenderSystem.bindDefaultUniforms(pass); pass.setUniform("DynamicTransforms", transforms);
            if (alternateUniforms != null) pass.setUniform(RingShaderContract.UNIFORM, alternateUniforms);
            pass.setUniform("Sampler0", current, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            pass.setUniform("Sampler1", previous, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            pass.setUniform("Sampler2", client.gameRenderer.levelLightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("Sampler3", walls, RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, true));
            if (offsets == null || first == end) {
                drawRange(pass, mesh, hidden, 0, vertexCount);
            } else if (first < end) {
                drawRange(pass, mesh, hidden, 0, offsets[0]);
                drawRange(pass, mesh, hidden, offsets[first], offsets[end]);
            } else {
                drawRange(pass, mesh, hidden, 0, offsets[end]);
                drawRange(pass, mesh, hidden, offsets[first], vertexCount);
            }
        };
        if (!deferred) return draw;
        return pass -> dev.ringworld.client.compat.IrisAtlasTarget.schedule(() -> {
            var color = dev.ringworld.client.RingShaderSupport.atlasColor(target.getColorTextureView());
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            var depth = target.getDepthTextureView();
            try (var scene = encoder.createRenderPass(() -> "RingWorld deferred Atlas", litLayout(color, depth),
                    color, depth)) {
                draw.accept(scene);
            }
            encoder.submit();
        });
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
