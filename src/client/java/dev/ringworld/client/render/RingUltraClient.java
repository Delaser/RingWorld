package dev.ringworld.client.render;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.RingClientPayloadTransport;
import dev.ringworld.net.RingUltraPayload;
import dev.ringworld.net.RingUltraRequest;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingUltraCoverage;
import dev.ringworld.world.RingVoxelStrip;
import java.util.Arrays;

import static dev.ringworld.world.RingVoxelStrip.WIDTH;

/** Render-owner mailbox. Published snapshots share immutable chunk arrays.
 * A late batch cannot repopulate a retired world or a previous selection. */
public final class RingUltraClient {
    private static RingUltraClient active;
    private static int serial;
    private static final boolean PROFILE = Boolean.getBoolean("ringworld.profileSurfaceBuilds");
    private final int session = ++serial;
    private final long hash;
    private final RingGeometry geometry;
    private final int[][] chunks;
    private final Object[] stamps, westEdges;
    private int center = -1, count;
    private long started, heartbeat, bytes;
    private Snapshot snapshot;

    private RingUltraClient(RingGeometry g, long hash) {
        this.hash = hash;
        geometry = g;
        chunks = new int[g.circumferenceChunks() * g.widthChunks()][];
        stamps = new Object[g.circumferenceBlocks() / WIDTH];
        westEdges = new Object[stamps.length];
    }

    static Snapshot request(RingGeometry g, long hash, int center) {
        if (!RingClientPayloadTransport.canSend(RingUltraRequest.ID)) return null;
        if (active == null || active.hash != hash || !active.geometry.equals(g)) {
            clear();
            active = new RingUltraClient(g, hash);
        }
        return active.update(center);
    }

    private Snapshot update(int target) {
        long now = System.nanoTime();
        if (center != target) {
            center = target;
            started = now;
            bytes = 0;
            heartbeat = 0;
            snapshot = null;
            int width = geometry.widthChunks();
            for (int x = 0; x < geometry.circumferenceChunks(); x++) {
                if (RingUltraCoverage.contains(geometry, center, x, geometry.minChunkZ())) continue;
                for (int i = x * width; i < (x + 1) * width; i++) {
                    if (chunks[i] != null) { chunks[i] = null; count--; }
                }
            }
        }
        if (heartbeat == 0 || now - heartbeat > 4_000_000_000L) {
            heartbeat = now;
            RingClientPayloadTransport.send(new RingUltraRequest(hash, session, center));
        }
        int expected = 2 * RingUltraCoverage.radius(geometry) / 16 * geometry.widthChunks();
        if (snapshot == null && count == expected) {
            snapshot = new Snapshot(geometry, chunks.clone(), stamps.clone(), westEdges.clone());
            if (PROFILE) RingWorldMod.LOGGER.info("Ultra ready center={} chunks={} bytes={} elapsedMs={}",
                    center, count, bytes, (now - started) / 1e6);
        }
        return snapshot;
    }

    public static void receive(RingUltraPayload packet) {
        var current = active;
        if (current == null || current.session != packet.session() || current.hash != packet.worldHash()) return;
        current.bytes += packet.bytes().length;
        if (!packet.decode(current::accept)) clear();
    }

    private void accept(int x, int z, int[] sample) {
        if (!RingUltraCoverage.contains(geometry, center, x, z)) return;
        int offset = x * geometry.widthChunks() + z - geometry.minChunkZ();
        if (Arrays.equals(chunks[offset], sample)) return;
        if (chunks[offset] == null) count++;
        chunks[offset] = sample;
        int strip = x * 16 / WIDTH;
        stamps[strip] = new Object();
        if ((x + 1) * 16 % WIDTH == 0) westEdges[strip] = stamps[strip];
        snapshot = null;
    }

    static void clear() {
        var old = active;
        active = null;
        if (old != null && RingClientPayloadTransport.canSend(RingUltraRequest.ID)) {
            RingClientPayloadTransport.send(new RingUltraRequest(old.hash, old.session, -1));
        }
    }

    record Snapshot(RingGeometry geometry, int[][] chunks, Object[] stamps, Object[] westEdges) {
        boolean same(Snapshot other, RingVoxelStrip.Tile tile) {
            int id = tile.x() / WIDTH;
            int west = Math.floorMod(id - 1, stamps.length);
            return other.stamps.length == stamps.length && stamps[id] == other.stamps[id]
                    && (tile.previousStep() == 0 || westEdges[west] == other.westEdges[west]);
        }

        int[] strip(RingVoxelStrip.Tile tile) {
            int height = geometry.widthBlocks();
            int[] result = new int[(WIDTH + 1) * height];
            for (int u = tile.previousStep() == 0 ? 0 : -1; u < WIDTH; u++) {
                int x = Math.floorMod(tile.x() + u, geometry.circumferenceBlocks());
                int offset = (u + 1) * height;
                for (int j = 0; j < geometry.widthChunks(); j++) {
                    int[] sample = chunks[(x >> 4) * geometry.widthChunks() + j];
                    int row = (geometry.minChunkZ() + j) * 16 - geometry.minWidthZ();
                    for (int z = Math.max(0, -row); z < Math.min(16, height - row); z++) {
                        result[offset++] = sample[z * 16 + (x & 15)];
                    }
                }
            }
            return result;
        }
    }
}
