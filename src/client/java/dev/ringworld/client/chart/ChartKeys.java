package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import java.util.Map;

/** Translate packed keys by component, avoiding carries across negative coordinates. */
public final class ChartKeys {
    private ChartKeys() {}

    public static long section(long key, RingChartShift s) {
        return SectionPos.asLong(SectionPos.x(key) + s.chunkX(), SectionPos.y(key),
                SectionPos.z(key) + s.chunkZ());
    }

    public static void sections(LongSet keys, RingChartShift s) {
        if (keys.isEmpty()) return;
        long[] previous = keys.toLongArray();
        keys.clear();
        for (long key : previous) keys.add(section(key, s));
    }

    public static void chunks(LongSet keys, RingChartShift s) {
        if (keys.isEmpty()) return;
        long[] previous = keys.toLongArray();
        keys.clear();
        for (long key : previous) {
            keys.add(ChunkPos.asLong((int) key + s.chunkX(), (int) (key >>> 32) + s.chunkZ()));
        }
    }

    public static <T> void blocks(Map<BlockPos, T> map, RingChartShift s) {
        if (map.isEmpty()) return;
        var copy = new java.util.HashMap<>(map);
        map.clear();
        copy.forEach((key, value) -> map.put(key.offset(s.dx(), 0, s.dz()), value));
    }
}
