package dev.ringworld.world;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * An optional railway may discover nodes with only a dimension key. Keep the
 * immutable saved geometry on each simulation or render owner separately.
 * Never infer a period from the current configuration or an orphan dimension.
 */
public final class RingTrackSpace {
    private RingTrackSpace() {}

    private static final ThreadLocal<RingGeometry> OVERWORLD = new ThreadLocal<>();
    private static final ThreadLocal<RingGeometry> NETHER = new ThreadLocal<>();

    public static void overworld(RingGeometry ring) {
        if (ring == null) OVERWORLD.remove();
        else OVERWORLD.set(ring);
    }

    public static void nether(RingGeometry ring) {
        if (ring == null) NETHER.remove();
        else NETHER.set(ring);
    }

    public static RingGeometry geometry(ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) return OVERWORLD.get();
        if (dimension == Level.NETHER) return NETHER.get();
        return null;
    }

    public interface Node {
        ResourceKey<Level> ringworld$dimension();
    }

    // Track keys count half blocks, including the half on the negative side of zero.
    public static int canonicalHalf(int half, int blocks) {
        return Math.floorMod(half, Math.multiplyExact(blocks, 2));
    }

    /** Short, straight graph edges are interpolated in the first endpoint's chart. */
    public static Vec3 endpoint(RingGeometry ring, Vec3 start, Vec3 end) {
        if (ring == null) return end;
        double x = ring.nearestImageX(end.x, start.x);
        double z = ring.nearestImageZ(end.z, start.z);
        return x == end.x && z == end.z ? end : new Vec3(x, end.y, z);
    }

    /** Create halves this sum immediately. Store the centre in its single owning chunk. */
    public static Vec3 axleSum(RingGeometry ring, Vec3 sum) {
        if (ring == null) return sum;
        double x = 2 * ring.wrapX(sum.x * .5);
        double z = 2 * ring.wrapZ(sum.z * .5);
        return x == sum.x && z == sum.z ? sum : new Vec3(x, sum.y, z);
    }
}
