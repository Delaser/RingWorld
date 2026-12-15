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
import java.util.BitSet;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.opengl.GL15;

import dev.ringworld.world.RingSurfacePatch;
import dev.ringworld.world.RingLayerBand;
import java.util.HexFormat;

/** Static, independently owned triangle pages for the legacy OpenGL renderer. */
final class RingSurfaceGpu {
    private RingSurfaceGpu() { }

    /** Native bytes are prepared on the serial worker; no GL calls occur here. */
    static PackedMesh packMesh(RingSurfaceMesh.Mesh mesh, int vertexArgb, int size, Plan prior) {
        int count = mesh.packedVertexCount();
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
                private boolean structure;
                @Override public void structure(boolean persistent) { structure = persistent; }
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
                    bytes.putFloat(structure && u > 7.5f ? u + 4f : u).putFloat(v);
                    bytes.put((byte)(color >>> 16)).put((byte)(color >>> 8)).put((byte)color).put((byte)(255 - drop));
                    drop = 0;
                }
            });
            if (bytes.hasRemaining()) throw new IllegalStateException("Surface mesh emitted too few vertices");
            bytes.flip();
            return new PackedMesh(bytes, new Plan(mesh, size, bytes, prior));
        } catch (RuntimeException | Error failure) {
            MemoryUtil.memFree(bytes);
            throw failure;
        }
    }

/** No GL objects escape onto the worker. Page digests include packed RGBA and intrinsic XYZ. */
    static final class Plan {
        final RingSurfacePatch patch;
        final int count, size;
        final int[] offsets;
        final BitSet[] structures;
        final RingSurfaceMeshBytes[] pages;
        final RingSurfaceMeshBytes identity;

        Plan(RingSurfaceMesh.Mesh mesh, int size, ByteBuffer submitted, Plan prior) {
            this.size = size;
            patch = mesh.patch();
            count = mesh.vertexCount();
            offsets = mesh.layerOffsets();
            pages = new RingSurfaceMeshBytes[1 + (count - 1) / size];
            structures = new BitSet[pages.length];
            ByteBuffer source = submitted.duplicate().order(submitted.order());
            ByteBuffer keys = ByteBuffer.allocate(4 * (2 + (offsets == null ? 0 : offsets.length)) + pages.length * 32);
            keys.putInt(size).putInt(count);
            if (offsets != null) for (int offset : offsets) keys.putInt(offset);
            for (int i = 0; i < pages.length; i++) {
                int length = Math.min(size, count - i * size);
                if (patch.skipsPage(i)) {
                    if (prior == null || prior.size != size || i >= prior.pages.length
                            || prior.pages[i].vertexCount() != length)
                        throw new IllegalStateException("missing retained Atlas page");
                    pages[i] = prior.pages[i];
                    structures[i] = prior.structures[i];
                } else {
                    if (offsets != null && (long)i * size + length > offsets[0]) {
                        structures[i] = RingSurfaceStructures.scan(source, Math.max(0, offsets[0] - i * size), length);
                    }
                    pages[i] = RingSurfaceMeshBytes.identify(source.slice(source.position(), length * 24), length, 24);
                    source.position(source.position() + length * 24);
                }
                keys.put(HexFormat.of().parseHex(pages[i].sha256()));
            }
            if (source.hasRemaining()) throw new IllegalStateException("extra packed vertices");
            String hash = RingSurfaceMeshBytes.identify(keys.flip(), 1, keys.capacity()).sha256();
            identity = new RingSurfaceMeshBytes(count, 24, hash);
        }
    }

    /** The staged and displayed meshes may share immutable buffers until publish or cancellation. */
    private static final class Page {
        private int references = 1;
        private final int vao = GlStateManager._glGenVertexArrays();
        private final int vbo = GlStateManager._glGenBuffers();

        Page(ByteBuffer data) {
            try {
                GlStateManager._glBindVertexArray(vao);
                GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
                DefaultVertexFormat.POSITION_TEX_COLOR.setupBufferState();
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
            } catch (RuntimeException | Error failure) {
                release();
                throw failure;
            }
        }

        Page retain() { references++; return this; }
        void release() {
            if (--references != 0) return;
            GlStateManager._glDeleteBuffers(vbo);
            GlStateManager._glDeleteVertexArrays(vao);
        }
    }

    static final class GpuMesh implements AutoCloseable {
        final Plan plan;
        private final Page[] pages;

        GpuMesh(Plan plan) {
            this.plan = plan;
            pages = new Page[plan.pages.length];
        }

        private void range(int start, int end) {
            while (start < end) {
                int index = start / plan.size;
                int first = start % plan.size;
                int length = Math.min(end - start, plan.size - first);
                GlStateManager._glBindVertexArray(pages[index].vao);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, first, length);
                start += length;
            }
        }

        // The normal band already owns the rest of the mesh. In the
        // omitted interval draw only measured built surfaces. Batch disjoint
        // runs per VAO instead of issuing a draw for every distant house.
        private void distant(int start, int end) {
            for (int p = start / plan.size; start < end; p++) {
                int first = start % plan.size;
                int length = Math.min(end - start, plan.size - first);
                start += length;
                BitSet bits = plan.structures[p];
                if (bits == null) continue;
                int limit = (first + length) / 6;
                int run = bits.nextSetBit(first / 6);
                if (run < 0 || run >= limit) continue;
                GlStateManager._glBindVertexArray(pages[p].vao);
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    var starts = stack.mallocInt(128);
                    var sizes = stack.mallocInt(128);
                    while (run >= 0 && run < limit) {
                        int stop = Math.min(limit, bits.nextClearBit(run));
                        starts.put(6 * run);
                        sizes.put(6 * (stop - run));
                        run = bits.nextSetBit(stop);
                        if (!starts.hasRemaining() || run < 0 || run >= limit) {
                            GL14.glMultiDrawArrays(GL11.GL_TRIANGLES, starts.flip(), sizes.flip());
                            starts.clear();
                            sizes.clear();
                        }
                    }
                }
            }
        }

        void draw(Matrix4f modelView, Matrix4f projection, ShaderInstance shader,
                  double cameraX, int circumference, int viewChunks) {
            BufferUploader.invalidate();
            try {
                for (int unit = 0; unit < 4; unit++) shader.setSampler("Sampler" + unit, RenderSystem.getShaderTexture(unit));
                shader.safeGetUniform("ModelViewMat").set(modelView);
                shader.safeGetUniform("ProjMat").set(projection);
                shader.safeGetUniform("ColorModulator").set(RenderSystem.getShaderColor());
                shader.safeGetUniform("FogColor").set(RenderSystem.getShaderFogColor());
                shader.apply();
                // The base and rims remain continuous. Only skip extra faces that
                // have fully faded, including a guard for centred end footprints.
                int[] edges = plan.offsets;
                if (edges == null || !Double.isFinite(cameraX)) {
                    range(0, plan.count);
                    return;
                }
                int n = edges.length - 1;
                double radius = RingLayerBand.drawRangeBlocks(viewChunks, RingLayerBand.bandWidth());
                int span = (int)Math.ceil(radius * n / circumference) + 2;
                if (2 * span + 1 >= n) {
                    range(0, plan.count);
                    return;
                }
                int center = (int)Math.floor((cameraX % circumference) * n / circumference);
                int start = Math.floorMod(center - span, n);
                int end = start + 2 * span + 1;
                if (end > n) {
                    range(0, edges[end - n]);
                    distant(edges[end - n], edges[start]);
                    range(edges[start], plan.count);
                } else {
                    range(0, edges[0]);
                    distant(edges[0], edges[start]);
                    range(edges[start], edges[end]);
                    distant(edges[end], plan.count);
                }
            } finally {
                shader.clear();
                GlStateManager._glBindVertexArray(0);
            }
        }

        @Override public void close() {
            for (int i = 0; i < pages.length; i++) {
                if (pages[i] != null) pages[i].release();
                pages[i] = null;
            }
        }
    }

    static Upload beginUpload(PackedMesh packed, GpuMesh displayed) {
        RenderSystem.assertOnRenderThread();
        return new Upload(packed, displayed);
    }

    static final class Upload implements AutoCloseable {
        static final int BYTES_PER_RENDER_CALL = 8 * 1024 * 1024;
        private GpuMesh replacement;
        private final ByteBuffer source;
        private int cursor;

        Upload(PackedMesh packed, GpuMesh displayed) {
            Plan plan = packed.plan;
            source = packed.bytes.asReadOnlyBuffer();
            replacement = new GpuMesh(plan);
            try {
                for (int i = 0; i < plan.pages.length; i++) {
                    if (!plan.patch.skipsPage(i)) continue;
                    if (displayed == null || i >= displayed.pages.length
                            || !plan.pages[i].equals(displayed.plan.pages[i]))
                        throw new IllegalStateException("displayed surface changed during preparation");
                    replacement.pages[i] = displayed.pages[i].retain();
                }
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        boolean complete() { return replacement != null && cursor == replacement.pages.length; }

        void advance() {
            RenderSystem.assertOnRenderThread();
            int budget = BYTES_PER_RENDER_CALL;
            BufferUploader.invalidate();
            try {
                while (!complete()) {
                    if (replacement.pages[cursor] == null) {
                        int bytes = replacement.plan.pages[cursor].vertexCount() * 24;
                        if (bytes > BYTES_PER_RENDER_CALL) throw new IllegalStateException("oversized surface page");
                        if (budget < bytes) return;
                        replacement.pages[cursor] = new Page(source.slice(source.position(), bytes));
                        source.position(source.position() + bytes);
                        budget -= bytes;
                    }
                    cursor++;
                }
                if (source.hasRemaining()) throw new IllegalStateException("incomplete page map");
            } finally {
                GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
                GlStateManager._glBindVertexArray(0);
            }
        }

        GpuMesh take() {
            RenderSystem.assertOnRenderThread();
            if (!complete()) throw new IllegalStateException("surface upload is incomplete");
            GpuMesh ready = replacement;
            replacement = null;
            return ready;
        }

        @Override public void close() {
            if (replacement != null) replacement.close();
            replacement = null;
        }
    }

    static final class PackedMesh implements AutoCloseable {
        private ByteBuffer bytes;
        private final Plan plan;

        PackedMesh(ByteBuffer bytes, Plan plan) { this.bytes = bytes; this.plan = plan; }
        RingSurfaceMeshBytes identity() { return plan.identity; }
        int vertexCount() { return plan.count; }
        @Override public void close() {
            if (bytes != null) MemoryUtil.memFree(bytes);
            bytes = null;
        }
    }
}
