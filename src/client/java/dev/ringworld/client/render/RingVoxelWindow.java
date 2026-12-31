package dev.ringworld.client.render;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.RingClientLodTuning;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.*;
import dev.ringworld.world.RingVoxelStrip.Tile;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import static dev.ringworld.world.RingVoxelStrip.WIDTH;

/** Opt-in live Ultra detail. Never cut the original draw until all
 * replacement pages exist. Only the render owner touches GPU objects. */
final class RingVoxelWindow {
    private static final int STRIPS_PER_GROUP = 4;
    private static final int NEAR = 3 * RingUltraCoverage.SNAP / WIDTH;
    private static final boolean PROFILE = Boolean.getBoolean("ringworld.profileSurfaceBuilds");
    private final RingSurfaceWorker worker;
    private Source source;
    private RingTerrainAtlas detail;
    private long checkedAt;
    private Target wanted, live, building;
    private RingSurfaceWorker.Groups<Tile, Batch> groups;
    private final Map<Tile, RingSurfaceGpu.VoxelMesh> loaded = new LinkedHashMap<>();
    private final Map<Tile, RingSurfaceGpu.VoxelMesh> staged = new LinkedHashMap<>();
    private long started, uploadNanos, worstUpload;
    private RingSurfaceGpu.VoxelIndices indices;
    private Draw cachedDraw;
    private org.joml.Matrix4f cachedClip;
    private boolean cachedCorrection;

    record Piece(RingSurfaceGpu.VoxelMesh mesh, BitSet hidden) {}
    record Draw(int first, int end, int groundEnd, Piece[] tiles, RingSurfaceGpu.VoxelIndices indices) {}
    private record Source(RingTerrainAtlas atlas, int rim, int bands, int stride) {}
    private record Target(Source source, int center, RingUltraClient.Snapshot coverage, RingTerrainAtlas detail) {}
    private record Batch(Map<Tile, RingSurfaceGpu.Quads> pieces) implements AutoCloseable {
        public void close() { pieces.values().forEach(RingSurfaceGpu.Quads::close); }
    }

    RingVoxelWindow(RingSurfaceWorker worker) { this.worker = worker; }

    /** Overlap cold reads with the existing whole-ring build. */
    void prime(RingTerrainAtlas atlas, Vec3 eye) {
        if (source != null || !atlas.isComplete() || atlas.sampleStep() != 1
                || !RingUltraCoverage.supported(atlas.geometry())) return;
        RingUltraClient.request(atlas.geometry(), atlas.worldHash(), RingUltraCoverage.center(atlas.geometry(), eye.x));
    }

    void source(RingTerrainAtlas atlas, int rim) {
        if (!atlas.isComplete() || atlas.sampleStep() != 1
                || !dev.ringworld.client.RingClientPayloadTransport.canSend(dev.ringworld.net.RingUltraRequest.ID)
                || !RingUltraCoverage.supported(atlas.geometry())) {
            clear();
            return;
        }
        var p = RingClientLodTuning.profile(atlas.geometry(), 16.0);
        int segments = p.circumferenceSegments();
        if (segments > atlas.columns() || segments % (atlas.columns() / WIDTH) != 0) {
            clear();
            return;
        }
        source = new Source(atlas, rim, p.widthBands(),
                6 * p.widthBands() * (segments / (atlas.columns() / WIDTH)));
    }

    private static List<Tile> plan(Target target) {
        var tiles = new ArrayList<Tile>();
        int outer = RingUltraCoverage.radius(target.source.atlas.geometry()) / WIDTH;
        boolean whole = outer * WIDTH * 2 == target.source.atlas.columns();
        int previous = !whole ? 0 : outer > NEAR ? 2 : 1;
        for (int i = -outer; i < outer; i++) {
            int x = Math.floorMod(target.center + i * WIDTH, target.source.atlas.columns());
            int step = i < -NEAR || i >= NEAR ? 2 : 1;
            tiles.add(new Tile(x, step, previous, !whole && i == outer - 1));
            previous = step;
        }
        return tiles;
    }

    private static Batch pack(Target target, List<Tile> dirty) {
        Source src = target.source;
        long start = System.nanoTime();
        var batch = new Batch(new LinkedHashMap<>());
        try {
            int enriched = 0;
            for (Tile tile : dirty) {
                int[] cover = target.coverage.strip(tile);
                if (cover != null) enriched++;
                var strip = new RingVoxelStrip(tile, target.detail, src.rim, src.bands, cover, src.atlas);
                batch.pieces.put(tile, new RingSurfaceGpu.Quads(strip));
            }
            if (PROFILE) RingWorldMod.LOGGER.info("Hybrid build tiles={} workerMs={} enriched={} packedBytes={}",
                    dirty.size(), (System.nanoTime() - start) / 1e6, enriched,
                    batch.pieces.values().stream().mapToLong(mesh -> mesh.count * 16L).sum());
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
            if (loaded.containsKey(tile) && building.coverage.same(live.coverage, tile)
                    && src.rim == live.source.rim && src.bands == live.source.bands
                    && building.detail.sameVoxelStrip(live.detail, tile.x())
                    && (src == live.source || (tile.previousStep() != 0 && !tile.last()))) continue;
            dirty.add(tile);
        }
        if (dirty.isEmpty()) {
            live = building;
            building = null;
            return;
        }
        Target next = building;
        groups = worker.new Groups<>(dirty, STRIPS_PER_GROUP, part -> pack(next, part), Batch::close);
    }

    private boolean stageNext() {
        var batch = groups.ready();
        if (batch == null) return false;
        long start = System.nanoTime();
        for (var entry : batch.pieces.entrySet()) {
            var key = entry.getKey();
            var packed = entry.getValue();
            if (staged.containsKey(key)) continue;
            if (upload == null) upload = new RingSurfaceGpu.VoxelMesh(packed);
            while (upload.uploadNext(packed)) {
                if (System.nanoTime() - start >= 900_000L) {
                    account(start);
                    return false;
                }
            }
            staged.put(key, upload);
            upload = null;
        }
        account(start);
        if (!groups.consumed()) return false;
        groups = null;
        return true;
    }

    private void discardStaging() {
        if (groups != null) groups.cancel();
        groups = null;
        building = null;
        if (upload != null) upload.close();
        upload = null;
        staged.values().forEach(RingSurfaceGpu.VoxelMesh::close);
        staged.clear();
    }

    private void advance() {
        try {
            if (!stageNext()) return;
        } catch (RuntimeException | Error failure) {
            // No displayed page has moved yet. Abandon both pending CPU groups
            // and only the new GPU buffers, even if this session stays active.
            try {
                discardStaging();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        // Keep the entire old window drawable until all replacement meshes are uploaded.
        var next = new LinkedHashMap<Tile, RingSurfaceGpu.VoxelMesh>();
        for (Tile key : plan(building)) {
            var fresh = staged.remove(key);
            next.put(key, fresh == null ? loaded.remove(key) : fresh);
        }
        loaded.values().forEach(RingSurfaceGpu.VoxelMesh::close);
        loaded.clear();
        cachedDraw = null;
        loaded.putAll(next);
        live = building;
        building = null;
        if (PROFILE) {
            long bytes = RingSurfaceGpu.VOXEL_PAGE * 2L, vertices = 0;
            for (var buffers : loaded.values()) {
                bytes += buffers.count * 16L;
                vertices += buffers.count;
            }
            RingWorldMod.LOGGER.info("Hybrid active center={} vertices={} bytes={} uploadMs={} maxSliceMs={} elapsedMs={}",
                    live.center, vertices, bytes, uploadNanos / 1e6, worstUpload / 1e6, (System.nanoTime() - started) / 1e6);
        }
    }
    private RingSurfaceGpu.VoxelMesh upload;

    private void account(long start) {
        long elapsed = System.nanoTime() - start;
        uploadNanos += elapsed;
        worstUpload = Math.max(worstUpload, elapsed);
    }

    /** Cull against the four real side planes only. The shader remaps far depth.
     * Each plane is normalized in ring space, so inflation is in blocks. */
    private static BitSet mask(RingSurfaceGpu.VoxelMesh mesh, org.joml.Vector4f[] planes, RingGeometry geometry, boolean correction) {
        int i = 0;
        double radius = geometry.radius();
        var hidden = new BitSet();
        for (var b : mesh.bounds) {
            double near = b.near, far = b.far;
            if (near < 256) { i++; continue; }
            double margin = 12;
            if (correction) margin += 320 * Math.max(Math.abs(1 - near/radius), Math.abs(1 - far/radius));
            for (var p : planes) {
                double upper = (p.x > 0 ? b.maxX : b.minX) * p.x
                        + (p.y > 0 ? b.maxY : b.minY) * p.y
                        + (p.z > 0 ? b.maxZ : b.minZ) * p.z + p.w;
                if (upper < -margin) {
                    hidden.set(i);
                    break;
                }
            }
            i++;
        }
        return hidden;
    }

    // A complete Atlas normally batches its texture for 3–10 seconds. Feeding a
    // fresh canopy to those older heights silently discards new layers. Keep one
    // bounded copy-on-write snapshot of the owner-thread Atlas for local faces.
    private void refreshDetail() {
        var base = source.atlas;
        long now = System.nanoTime();
        if (detail == null || detail.worldHash() != base.worldHash() || !detail.geometry().equals(base.geometry())) {
            detail = base;
            checkedAt = 0;
        }
        if (checkedAt != 0 && now - checkedAt < 200_000_000L) return;
        checkedAt = now;
        var current = ClientRingState.terrainAtlas();
        if (current == null || !current.isComplete() || current.sampleStep() != 1
                || current.worldHash() != base.worldHash() || !current.geometry().equals(base.geometry())) return;
        if (detail.contentFingerprint() != current.contentFingerprint()) {
            detail = current.contentFingerprint() == base.contentFingerprint() ? base : current.snapshot();
        }
    }

    Draw prepare(Vec3 eye, Matrix4fc view, Matrix4fc projection, boolean correction) {
        if (source == null) return null;
        var geometry = source.atlas.geometry();
        int length = source.atlas.columns();
        int center = RingUltraCoverage.center(geometry, eye.x);
        var coverage = RingUltraClient.request(geometry, source.atlas.worldHash(), center);
        if (groups != null) advance();
        if (coverage == null) wanted = null;
        else if (groups == null) {
            refreshDetail();
            if (wanted == null || wanted.source != source || center != wanted.center
                    || coverage != wanted.coverage || detail != wanted.detail) {
                wanted = new Target(source, center, coverage, detail);
            }
        }
        if (groups == null && wanted != null && !wanted.equals(live)) begin();
        if (live == null || live.source.atlas.worldHash() != source.atlas.worldHash()) return null;
        int distance = Math.abs(live.center - center);
        if (Math.min(distance, length - distance) > RingUltraCoverage.SNAP) return null;
        int stride = live.source.stride;
        int range = RingUltraCoverage.radius(geometry);
        int begin = Math.floorMod(live.center - range, length);
        int end = (live.center + range) % length;
        var clip = new org.joml.Matrix4f(projection).mul(view)
                .translate(0, (float)geometry.physicalRadiusAt(eye.y), (float)-eye.z)
                .rotateZ((float)(-geometry.wrapX(eye.x) / geometry.radius()));
        if (cachedDraw != null && cachedCorrection == correction && clip.equals(cachedClip)) {
            return cachedDraw;
        }
        Piece[] pieces = new Piece[loaded.size()];
        int index = 0;
        var planes = new org.joml.Vector4f[4];
        for (int i = 0; i < 4; i++) planes[i] = clip.frustumPlane(i, new org.joml.Vector4f());
        boolean cull = geometry.radius() > 768 && Math.abs(eye.x) < 1048576
                && Math.abs(eye.y) < 65536 && Math.abs(eye.z) < 1048576
                && !Boolean.getBoolean("ringworld.voxelNoCull");
        for (var mesh : loaded.values()) {
            pieces[index++] = new Piece(mesh, cull ? mask(mesh, planes, geometry, correction) : null);
        }
        if (indices == null) indices = new RingSurfaceGpu.VoxelIndices();
        var result = new Draw(begin / WIDTH * stride, end / WIDTH * stride, length / WIDTH * stride, pieces, indices);
        cachedDraw = result;
        cachedClip = clip;
        cachedCorrection = correction;
        return result;
    }

    boolean ready() { return source == null || (wanted != null && wanted.source == source && wanted.equals(live)); }

    void clear() {
        RingUltraClient.clear();
        discardStaging();
        if (indices != null) indices.close();
        indices = null;
        cachedDraw = null;
        loaded.values().forEach(RingSurfaceGpu.VoxelMesh::close);
        loaded.clear();
        wanted = live = null;
        source = null;
        detail = null;
        checkedAt = 0;
    }
}
