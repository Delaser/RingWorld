package dev.ringworld.client.render;

import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Keeps the local Atlas visible behind a cold destination until real terrain can cover it. */
final class RingTeleportCoverage {
    private Vec3 previous;
    private boolean waiting;
    private long nextCheck, readySince;
    private int viewDistance;
    private long idleAt;
    private boolean observeEnd;
    private static final long CHECK_NS = 100_000_000L;
    private static final long FADE_NS = 350_000_000L;

    float opacity(Minecraft client, RingGeometry geometry, Vec3 camera) {
        long now = System.nanoTime();
        if (client.level == null) return 0;
        beginFrame(camera, now);
        if (!waiting) return 0;
        trackDistance(client.options.getEffectiveRenderDistance(), now);
        if (checkDue(now)) {
            boolean drained = consumeIdle(now) || client.levelRenderer.hasRenderedAllSections();
            check(now, drained && chunksArrived(client, geometry, camera));
        }
        return fade(now);
    }

    void beginFrame(Vec3 camera, long now) {
        if (previous == null || previous.distanceToSqr(camera) >= 16 * 16) {
            waiting = true;
            readySince = idleAt = 0;
            nextCheck = now;
        } else if (waiting && (chunk(previous.x) != chunk(camera.x) || chunk(previous.z) != chunk(camera.z))) {
            idleAt = 0;
            // Do not finish fading on proof from the old footprint. A ready
            // neighbour keeps its progress, a missing fringe restores cover.
            if (readySince != 0) nextCheck = now;
        }
        previous = camera;
    }

    private static int chunk(double x) { return (int)Math.floor(x) >> 4; }

    boolean checkDue(long now) { return now >= nextCheck; }

    void trackDistance(int distance, long now) {
        if (viewDistance != distance) {
            viewDistance = distance;
            idleAt = readySince = 0;
            nextCheck = now;
        }
    }

    // Some renderers submit section jobs during extraction, just before our
    // uniforms are set. The queue can drain between every pair of polls
    // and still look busy here. Keep one end-of-frame observation per poll.
    void frameEnded(Minecraft client) {
        if (!observeEnd) return;
        recordIdle(client.level != null && client.levelRenderer.hasRenderedAllSections(), System.nanoTime());
    }

    void recordIdle(boolean idle, long now) {
        if (observeEnd && idle) idleAt = now;
        observeEnd = false;
    }

    boolean consumeIdle(long now) {
        // A normal poll can land a frame late. Reject evidence after a missed interval.
        boolean idle = idleAt != 0 && now - idleAt < 2 * CHECK_NS;
        idleAt = 0;
        return idle;
    }

    void check(long now, boolean ready) {
        nextCheck = now + CHECK_NS;
        if (!ready) readySince = 0;
        else if (readySince == 0) readySince = now;
    }

    float fade(long now) {
        float fade = readySince == 0 ? 0 : (float)(now - readySince) / FADE_NS;
        if (fade >= 1) waiting = false;
        observeEnd = waiting && idleAt == 0;
        return Math.max(0, 1 - fade);
    }

    private static boolean chunksArrived(Minecraft client, RingGeometry geometry, Vec3 camera) {
        int x = chunk(camera.x), z = chunk(camera.z);
        // At exactly half a lap the two chart images address one canonical chunk.
        // A server need only send one image, so never wait for both antipodes.
        int radius = Math.min(client.options.getEffectiveRenderDistance(), (geometry.circumferenceChunks() - 1) / 2);
        var chunks = client.level.getChunkSource();
        for (int dz = Math.max(-radius, geometry.minChunkZ() - z);
                dz <= Math.min(radius, geometry.maxChunkZ() - z); dz++) {
            int extent = (int)Math.sqrt(radius * radius - dz * dz);
            for (int dx = -extent; dx <= extent; dx++) {
                if (!chunks.hasChunk(x + dx, z + dz)) return false;
            }
        }
        return true;
    }

    void clear() {
        previous = null;
        observeEnd = false;
        idleAt = 0;
        waiting = false;
    }
}
