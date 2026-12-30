package dev.ringworld.client.render;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.RingClientLodTuning;
import dev.ringworld.world.*;
import dev.ringworld.world.RingVoxelStrip.Tile;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import static dev.ringworld.world.RingVoxelStrip.WIDTH;

/** Opt-in Large High experiment. Never cut the original draw until all
 * replacement pages exist. Only the render owner touches GPU objects. */
final class RingVoxelWindow {
    private static final int NEAR = 3, OUTER = 6;
    private static final boolean PROFILE = Boolean.getBoolean("ringworld.profileSurfaceBuilds");
    private final RingSurfaceWorker worker;
    private Source source;
    private Target wanted, live, building;
    private CompletableFuture<Batch> future;
    private final Map<Tile, RingSurfaceBuffers> loaded = new LinkedHashMap<>();
    private final Map<Tile, RingSurfaceBuffers> staged = new LinkedHashMap<>();
    private long started, uploadNanos, worstUpload;

    record Piece(RingSurfaceBuffers mesh, BitSet hidden) {}
    record Draw(int first, int end, int groundEnd, Piece[] tiles) {}
    private record Source(RingTerrainAtlas atlas, RingSurfacePatch patch, int rim, int bands, int stride) {}
    private record Target(Source source, int center) {}
    private record Batch(Map<Tile, RingSurfacePackedMesh> pieces) implements AutoCloseable {
        public void close() { pieces.values().forEach(RingSurfacePackedMesh::close); }
    }

    RingVoxelWindow(RingSurfaceWorker worker) { this.worker = worker; }

    void source(RingTerrainAtlas atlas, RingSurfacePatch patch, RingLodQuality quality, int rim) {
        if (quality != RingLodQuality.HIGH || !atlas.isComplete() || atlas.sampleStep() != 1
                || atlas.columns() != 32768 || atlas.rows() != 512) {
            clear();
            return;
        }
        var p = RingClientLodTuning.profile(atlas.geometry(), 16.0);
        int segments = p.circumferenceSegments();
        if (segments > atlas.columns() || segments % (atlas.columns() / WIDTH) != 0) {
            clear();
            return;
        }
        source = new Source(atlas, patch, rim, p.widthBands(),
                6 * p.widthBands() * (segments / (atlas.columns() / WIDTH)));
    }

    private static List<Tile> plan(Target target) {
        var tiles = new ArrayList<Tile>();
        int previous = 0;
        for (int i = -OUTER; i < OUTER; i++) {
            int x = Math.floorMod(target.center + i * WIDTH, target.source.atlas.columns());
            int step = i < -NEAR || i >= NEAR ? 2 : 1;
            tiles.add(new Tile(x, step, previous, i == OUTER - 1));
            previous = step;
        }
        return tiles;
    }

    // QA-only data exported from a frozen world. No file path comes from a server.
    private static int[] cover(Source src, Tile tile) {
        String directory = System.getProperty("ringworld.voxelCover");
        if (directory == null) return null;
        int height = src.atlas.rows();
        int[] data = new int[(WIDTH + 1) * height];
        for (int pass = 0; pass < (tile.previousStep() == 0 ? 1 : 2); pass++) {
            int id = Math.floorMod(tile.x() / WIDTH - pass, src.atlas.columns() / WIDTH);
            var path = java.nio.file.Path.of(directory, id + ".bin.gz");
            if (!java.nio.file.Files.isRegularFile(path)) return null;
            try (var in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                    new java.util.zip.GZIPInputStream(java.nio.file.Files.newInputStream(path))))) {
                if (in.readInt() != 0x52574831 || in.readLong() != src.atlas.worldHash() || in.readInt() != id) {
                    throw new java.io.IOException("coverage input does not match Atlas tile " + id);
                }
                if (pass == 1) in.skipNBytes((long)(WIDTH - 1) * height * 4);
                for (int i = pass == 1 ? 0 : height, n = pass == 1 ? height : data.length; i < n; i++) data[i] = in.readInt();
                if (in.read() != -1) throw new java.io.IOException("unexpected trailing data");
            } catch (java.io.IOException bad) {
                RingWorldMod.LOGGER.warn("Discarding optional foliage data", bad);
                return null;
            }
        }
        return data;
    }

    private static Batch pack(Source src, List<Tile> dirty) {
        long start = System.nanoTime();
        var batch = new Batch(new LinkedHashMap<>());
        try {
            int enriched = 0;
            for (Tile tile : dirty) {
                int[] cover = cover(src, tile);
                if (cover != null) enriched++;
                var strip = new RingVoxelStrip(tile, src.atlas, src.rim, src.bands, cover);
                batch.pieces.put(tile, RingSurfacePackedMesh.pack(strip.vertexCount(), null, -1, strip::emit));
            }
            if (PROFILE) RingWorldMod.LOGGER.info("Hybrid build tiles={} workerMs={} enriched={}",
                    dirty.size(), (System.nanoTime() - start) / 1e6, enriched);
            return batch;
        } catch (RuntimeException | Error failure) {
            batch.close();
            throw failure;
        }
    }

    private void begin() {
        started = System.nanoTime();
        uploadNanos = worstUpload = 0;
        building = wanted;
        var dirty = new ArrayList<Tile>();
        Source src = building.source;
        for (Tile tile : plan(building)) {
            if (loaded.containsKey(tile) && (src == live.source || src.patch.sameStrip(live.source.patch, tile.x(), WIDTH))) continue;
            dirty.add(tile);
        }
        future = CompletableFuture.supplyAsync(() -> pack(src, dirty), worker);
    }

    private void advance() {
        if (!future.isDone()) return;
        var batch = future.join();
        long start = System.nanoTime();
        for (var entry : batch.pieces.entrySet()) {
            var key = entry.getKey();
            var packed = entry.getValue();
            if (staged.containsKey(key)) continue;
            if (upload == null) upload = new RingSurfaceBuffers(
                    new RingSurfacePageKey.Layout(RingSurfacePatch.FULL, packed.keys(), packed.vertexCount()));
            while (upload.uploadNext(packed, null)) {
                if (System.nanoTime() - start >= 900_000L) {
                    account(start);
                    return;
                }
            }
            upload.finish(null);
            staged.put(key, upload);
            upload = null;
        }
        account(start);
        var next = new LinkedHashMap<Tile, RingSurfaceBuffers>();
        for (Tile key : plan(building)) {
            var fresh = staged.remove(key);
            next.put(key, fresh == null ? loaded.remove(key) : fresh);
        }
        loaded.values().forEach(RingSurfaceBuffers::close);
        loaded.clear();
        loaded.putAll(next);
        live = building;
        building = null;
        future = null;
        worker.release(batch::close);
        if (PROFILE) {
            long bytes = 0, vertices = 0;
            for (var buffers : loaded.values()) {
                for (var page : buffers.layout.keys()) bytes += page.uploadBytes();
                vertices += buffers.layout.vertexCount();
            }
            RingWorldMod.LOGGER.info("Hybrid active center={} vertices={} bytes={} uploadMs={} maxSliceMs={} elapsedMs={}",
                    live.center, vertices, bytes, uploadNanos / 1e6, worstUpload / 1e6, (System.nanoTime() - started) / 1e6);
        }
    }
    private RingSurfaceBuffers upload;

    private void account(long start) {
        long elapsed = System.nanoTime() - start;
        uploadNanos += elapsed;
        worstUpload = Math.max(worstUpload, elapsed);
    }

    /** Cull against the four real side planes only. The shader remaps far depth.
     * Each plane is normalized in ring space, so inflation is in blocks. */
    private static BitSet mask(RingSurfaceBuffers mesh, org.joml.Vector4f[] planes, double radius, boolean correction) {
        int i = 0;
        var hidden = new BitSet();
        for (var page : mesh.layout.keys()) {
            if (page.bounds().isEmpty()) return null;
            for (var b : page.bounds()) {
                double margin = 8;
                if (correction) margin += 320 * Math.max(Math.abs(1 - b.inner()/radius), Math.abs(1 - b.outer()/radius));
                for (var p : planes) {
                    double upper = (p.x > 0 ? b.maxX() : b.minX()) * p.x
                            + (p.y > 0 ? b.maxY() : b.minY()) * p.y
                            + (p.z > 0 ? b.maxZ() : b.minZ()) * p.z + p.w;
                    if (upper < -margin) {
                        hidden.set(i);
                        break;
                    }
                }
                i++;
            }
        }
        return hidden;
    }

    Draw prepare(Vec3 eye, Matrix4fc view, Matrix4fc projection, boolean correction) {
        if (source == null) return null;
        var geometry = source.atlas.geometry();
        int length = source.atlas.columns();
        int center = (int)(geometry.wrapX(eye.x + WIDTH * 0.5) / WIDTH) * WIDTH;
        if (wanted == null || wanted.source != source || center != wanted.center) wanted = new Target(source, center);
        if (future != null) advance();
        if (future == null && !wanted.equals(live)) begin();
        if (live == null || live.source.atlas.worldHash() != source.atlas.worldHash()) return null;
        int distance = Math.abs(live.center - center);
        if (Math.min(distance, length - distance) > WIDTH) return null;
        int stride = live.source.stride;
        int begin = Math.floorMod(live.center - OUTER * WIDTH, length);
        int end = (live.center + OUTER * WIDTH) % length;
        Piece[] pieces = new Piece[loaded.size()];
        int index = 0;
        var clip = new org.joml.Matrix4f(projection).mul(view)
                .translate(0, (float)geometry.physicalRadiusAt(eye.y), (float)-eye.z)
                .rotateZ((float)(-geometry.wrapX(eye.x) / geometry.radius()));
        var planes = new org.joml.Vector4f[4];
        for (int i = 0; i < 4; i++) planes[i] = clip.frustumPlane(i, new org.joml.Vector4f());
        boolean cull = !Boolean.getBoolean("ringworld.voxelNoCull");
        for (var mesh : loaded.values()) {
            pieces[index++] = new Piece(mesh, cull ? mask(mesh, planes, geometry.radius(), correction) : null);
        }
        return new Draw(begin / WIDTH * stride, end / WIDTH * stride, length / WIDTH * stride, pieces);
    }

    boolean ready() { return source == null || (wanted != null && wanted.source == source && wanted.equals(live)); }

    void clear() {
        if (future != null) worker.abandon(future, Batch::close);
        if (upload != null) upload.close();
        loaded.values().forEach(RingSurfaceBuffers::close);
        staged.values().forEach(RingSurfaceBuffers::close);
        loaded.clear();
        staged.clear();
        wanted = live = building = null;
        future = null;
        upload = null;
        source = null;
    }
}
