package dev.ringworld.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import dev.ringworld.world.RingSurfaceMesh;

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
    private final Batch[] batches;
    private final RingSurfacePageKey[] keys;

    static RingSurfacePackedMesh pack(RingSurfaceMesh.Mesh mesh, int vertexArgb) {
        var packed = new RingSurfacePackedMesh(mesh.packedVertexCount(), mesh.layerOffsets());
        try {
            var writer = packed.new Writer(vertexArgb);
            mesh.emitTriangles(writer);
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
        batches = new Batch[layout.batchCount()];
    }

    int vertexCount() { return layout.vertices(); }
    int[] layerOffsets() { return layerOffsets; }
    RingSurfacePageKey[] keys() { return keys; }

    /** Source slots exclude retained pages. A batch's last page may be short. */
    ByteBuffer page(int sourcePage) {
        int count = keys[sourcePage].count();
        var buffer = batches[layout.batch(sourcePage)].data.vertexBuffer();
        int offset = layout.firstVertexInBatch(sourcePage) * STRIDE;
        return buffer.slice(buffer.position() + offset, count * STRIDE);
    }

    private final class Writer implements RingSurfaceMesh.VertexConsumer {
        private final int baseColor;
        private int color;
        private int emitted;
        private int remaining;
        private int batchIndex;
        private BufferBuilder builder;

        Writer(int argb) { color = baseColor = argb; }

        @Override public void sideColor(int rgb) { color = rgb < 0 ? baseColor : 0xFF000000 | rgb; }

        @Override public void vertex(float x, float y, float z, float u, float v) {
            if (remaining == 0) {
                if (emitted == vertexCount()) throw new IllegalStateException("too many surface vertices");
                remaining = layout.batchVertices(batchIndex);
                var batch = new Batch(remaining);
                batches[batchIndex] = batch;
                builder = RingSurfaceGpu.triangleBuilder(batch.allocator, DefaultVertexFormat.POSITION_TEX_COLOR);
            }
            builder.addVertex(x, y, z).setUv(u, v).setColor(color);
            emitted++;
            if (--remaining == 0) {
                var batch = batches[batchIndex];
                batch.data = builder.buildOrThrow();
                var bytes = batch.data.vertexBuffer();
                int[] unique = RingSurfacePageIndices.pack(bytes, batch.vertices, STRIDE);
                var local = RingSurfacePageKey.compute(bytes, batch.vertices, unique);
                System.arraycopy(local, 0, keys, layout.firstPage(batchIndex), local.length);
                batchIndex++;
                builder = null;
            }
        }
    }

    private static final class Batch implements AutoCloseable {
        final int vertices;
        final ByteBufferBuilder allocator;
        MeshData data;

        Batch(int vertices) {
            this.vertices = vertices;
            allocator = ByteBufferBuilder.exactlySized(Math.multiplyExact(vertices, STRIDE));
        }

        @Override public void close() {
            try { if (data != null) data.close(); } finally { allocator.close(); }
        }
    }

    @Override public void close() {
        for (var batch : batches) if (batch != null) batch.close();
    }
}
