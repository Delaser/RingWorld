package dev.ringworld.client.compat;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingStreamingProxyCoverage;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.function.LongPredicate;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;

/** First-build gaps captured alongside one renderer-owned terrain draw list. */
public final class SodiumListCoverage {
    private final LongArrayList unbuilt = new LongArrayList();
    private boolean sawVisibleSection;

    public void visit(boolean visible, int x, int y, int z, boolean built) {
        // Both 1.20.1 cullers also call the collector for rejected nodes to schedule rebuilds.
        if (!visible) return;
        sawVisibleSection = true;
        if (!built) unbuilt.add(SectionPos.asLong(x, y, z));
    }

    public boolean ready(RingGeometry geometry, Vec3 eye, double opaqueFrom, LongPredicate emptySection) {
        if (!sawVisibleSection) return false;
        for (int i = 0; i < unbuilt.size(); i++) {
            long key = unbuilt.getLong(i);
            int x = SectionPos.x(key), z = SectionPos.z(key);
            if (geometry.isExteriorChunkZ(z)) continue;
            if (!RingStreamingProxyCoverage.intersectsNonOpaqueProxyRegion(geometry, eye.x, eye.z,
                    x * 16.0, x * 16.0 + 16, z * 16.0, z * 16.0 + 16, opaqueFrom)) continue;
            if (!emptySection.test(key)) return false;
        }
        return true;
    }

    public interface Owner {
        SodiumListCoverage ringworld$coverage();
        void ringworld$setCoverage(SodiumListCoverage coverage);
    }
}
