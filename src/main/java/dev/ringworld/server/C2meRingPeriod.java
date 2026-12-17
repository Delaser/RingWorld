package dev.ringworld.server;

import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTicketSpace;
import java.lang.ref.WeakReference;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Publish one immutable topology to a scheduler, its holders and its generation locks. */
public interface C2meRingPeriod {
    record Chart(RingGeometry geometry, WeakReference<ServerLevel> world) {}

    Chart ringworld$chart();
    void ringworld$setChart(Chart chart);

    default long ringworld$canonical(long key) {
        Chart chart = ringworld$chart();
        if (chart == null || key == ChunkPos.INVALID_CHUNK_POS) return key;
        if (ExternalChunkSpace.owns(chart.world().get(), chart.geometry(), ChunkPos.getX(key), ChunkPos.getZ(key))) {
            return key;
        }
        return RingTicketSpace.canonical(key, chart.geometry());
    }

    default ChunkPos ringworld$canonical(ChunkPos pos) {
        long packed = pos.toLong();
        long canonical = ringworld$canonical(packed);
        return canonical == packed ? pos : new ChunkPos(canonical);
    }
}
