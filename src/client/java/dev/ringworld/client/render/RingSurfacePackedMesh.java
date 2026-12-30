package dev.ringworld.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.ringworld.world.RingSurfaceMesh;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * Worker-owned triangle batches in packed page order. A Large High mesh can
 * exceed Minecraft's 0xffffff vertex limit for a single BufferBuilder. Split
 * between complete pages so indices, hashes, patch slots and layer offsets
 * have exactly the same order as in a single uninterrupted stream.
 */
final class RingSurfacePackedMesh implements AutoCloseable {
    private static final int STRIDE = DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize();

    private final RingSurfacePageIndices.Batches layout;
    private final int[] layerOffsets;
    private final ByteBuffer[] pages;
    private final RingSurfacePageKey[] keys;

    static RingSurfacePackedMesh pack(RingSurfaceMesh.Mesh mesh, int vertexArgb) {
        return pack(mesh.packedVertexCount(), mesh.layerOffsets(), vertexArgb, mesh::emitTriangles);
    }

    static RingSurfacePackedMesh pack(int count, int[] offsets, int vertexArgb,
            java.util.function.Consumer<RingSurfaceMesh.VertexConsumer> emit) {
        var packed = new RingSurfacePackedMesh(count, offsets);
        // The raw triangle list is temporary. Keep only the bytes the GPU
        // consumes, including the local indices, until the owner uploads them.
        try (var scratch = ByteBufferBuilder.exactlySized(Math.multiplyExact(packed.layout.batchVertices(0), STRIDE))) {
            var writer = packed.new Writer(vertexArgb, scratch);
            emit.accept(writer);
            if (writer.emitted != packed.vertexCount()) throw new IllegalStateException("surface vertex count mismatch");
            return packed;
        } catch (RuntimeException | Error failure) {
            packed.close();
            throw failure;
        }
    }

    private RingSurfacePackedMesh(int count, int[] offsets) {
        layout = new RingSurfacePageIndices.Batches(count);
        layerOffsets = offsets;
        keys = new RingSurfacePageKey[layout.pageCount()];
        pages = new ByteBuffer[keys.length];
    }

    int vertexCount() { return layout.vertices(); }
    int[] layerOffsets() { return layerOffsets; }
    RingSurfacePageKey[] keys() { return keys; }

    /** Source slots exclude retained pages. A batch's last page may be short. */
    ByteBuffer page(int sourcePage) {
        return pages[sourcePage].slice();
    }

    private final class Writer implements RingSurfaceMesh.VertexConsumer {
        private final int baseColor;
        private final ByteBufferBuilder scratch;
        private int color;
        private int emitted;
        private int remaining;
        private int batchIndex;
        private BufferBuilder builder;

        Writer(int argb, ByteBufferBuilder scratch) {
            color = baseColor = argb;
            this.scratch = scratch;
        }

        @Override public void sideColor(int rgb) { color = rgb < 0 ? baseColor : 0xFF000000 | rgb; }

        @Override public void vertex(float x, float y, float z, float u, float v) {
            if (remaining == 0) {
                if (emitted == vertexCount()) throw new IllegalStateException("too many surface vertices");
                remaining = layout.batchVertices(batchIndex);
                builder = RingSurfaceGpu.triangleBuilder(scratch, DefaultVertexFormat.POSITION_TEX_COLOR);
            }
            builder.addVertex(x, y, z).setUv(u, v).setColor(color);
            emitted++;
            if (--remaining == 0) {
                try (var batch = builder.buildOrThrow()) {
                    var bytes = batch.vertexBuffer();
                    int count = layout.batchVertices(batchIndex);
                    int[] unique = RingSurfacePageIndices.pack(bytes, count, STRIDE);
                    var local = RingSurfacePageKey.compute(bytes, count, unique);
                    for (int i = 0; i < local.length; i++) {
                        int page = layout.firstPage(batchIndex) + i;
                        keys[page] = local[i];
                        int size = local[i].uploadBytes();
                        // Transfer ownership before the copy so pack() also
                        // releases a partially written page on failure.
                        pages[page] = MemoryUtil.memAlloc(size);
                        int offset = layout.firstVertexInBatch(page) * STRIDE;
                        pages[page].put(0, bytes, bytes.position() + offset, size);
                    }
                }
                batchIndex++;
                builder = null;
            }
        }
    }

    @Override public void close() {
        for (int i = 0; i < pages.length; i++) {
            if (pages[i] != null) MemoryUtil.memFree(pages[i]);
            pages[i] = null;
        }
    }
}
