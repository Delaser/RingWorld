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

    static final int VOXEL_PAGE = RingSurfacePageIndices.PAGE_VERTICES / 2;
    static final int VOXEL_GROUP = VOXEL_PAGE / 24;

    /** Each strip emits exactly A B C A C D. Keep the four corners in order,
     * with one fixed unsigned-short index pattern, no triangle hash table. */
    static RingSurfacePackedMesh voxels(dev.ringworld.world.RingVoxelStrip strip) {
        if (STRIDE != 24 || java.nio.ByteOrder.nativeOrder() != java.nio.ByteOrder.LITTLE_ENDIAN) {
            throw new IllegalStateException("Unsupported Ultra vertex layout");
        }
        var result = new RingSurfacePackedMesh(strip.vertexCount(), null, VOXEL_PAGE);
        try {
            var writer = result.new Quads();
            strip.emit(writer);
            if (writer.emitted != result.vertexCount()) throw new IllegalStateException("short voxel mesh");
            return result;
        } catch (RuntimeException | Error failure) {
            result.close();
            throw failure;
        }
    }

    private final class Quads implements RingSurfaceMesh.VertexConsumer {
        private ByteBuffer data;
        private int emitted, local, count, color = -1;

        @Override public void sideColor(int rgb) {
            color = rgb < 0 ? -1 : 0xff000000 | ((rgb & 255) << 16) | (rgb & 0xff00) | ((rgb >> 16) & 255);
        }

        @Override public void vertex(float x, float y, float z, float u, float v) {
            if (data == null) {
                count = Math.min(vertexCount() - emitted, VOXEL_PAGE);
                local = 0;
                data = MemoryUtil.memAlloc(count / 6 * (4 * STRIDE + 12)).order(java.nio.ByteOrder.nativeOrder());
                pages[emitted / VOXEL_PAGE] = data;
            }
            int corner = local % 6;
            if (corner != 3 && corner != 4) data.putFloat(x).putFloat(y).putFloat(z).putFloat(u).putFloat(v).putInt(color);
            emitted++;
            if (++local == count) finish();
        }

        private void finish() {
            int unique = count / 6 * 4;
            for (int i = 0; i < unique; i += 4) {
                data.putShort((short)i).putShort((short)(i + 1)).putShort((short)(i + 2))
                        .putShort((short)i).putShort((short)(i + 2)).putShort((short)(i + 3));
            }
            data.flip();
            var bounds = new java.util.ArrayList<RingSurfacePageBounds>();
            for (int i = 0; i < unique; i += VOXEL_GROUP / 6 * 4) {
                int n = Math.min(unique - i, VOXEL_GROUP / 6 * 4);
                bounds.add(RingSurfacePageBounds.read(data.slice(i * STRIDE, n * STRIDE), n, STRIDE));
            }
            var hash = com.google.common.hash.Hashing.murmur3_128().hashBytes(data.slice());
            keys[(emitted - 1) / VOXEL_PAGE] = new RingSurfacePageKey(count, unique, STRIDE, hash, java.util.List.copyOf(bounds));
            data = null;
        }
    }

    private RingSurfacePackedMesh(int count, int[] offsets) {
        this(count, offsets, RingSurfacePageIndices.PAGE_VERTICES);
    }

    private RingSurfacePackedMesh(int count, int[] offsets, int pageSize) {
        layout = new RingSurfacePageIndices.Batches(count);
        layerOffsets = offsets;
        keys = new RingSurfacePageKey[Math.ceilDiv(count, pageSize)];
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
