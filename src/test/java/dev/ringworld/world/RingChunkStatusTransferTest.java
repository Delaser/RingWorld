package dev.ringworld.world;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingChunkStatusTransferTest {
    @Test void preservesPartialLightDataAndNeighboursAcrossBothAxes() {
        for (int direction : new int[]{-1, 1}) {
            var shift = new RingChartShift(65536 * direction, -65536 * direction);
            var active = new Long2IntOpenHashMap();
            var expected = new Long2IntOpenHashMap();
            for (int x = -2; x <= 2; ++x) for (int z = -2; z <= 2; ++z) {
                int flags = x == -2 ? 1 : z == 2 ? 2 : 3;
                active.put(ChunkPos.asLong(x, z), flags);
                expected.put(ChunkPos.asLong(x + shift.chunkX(), z + shift.chunkZ()), flags);
            }
            RingChunkStatusTransfer.move(active, shift,
                    (x, z, flags) -> assertEquals(flags, active.remove(ChunkPos.asLong(x, z))),
                    (x, z, flags) -> assertEquals(0, active.put(ChunkPos.asLong(x, z), flags)));
            assertEquals(expected, active);
        }
    }

    @Test void unloadsBeforeAddingEvenWhenAddressesOverlapAndSkipsTheIdentity() {
        var active = new Long2IntOpenHashMap();
        active.put(ChunkPos.asLong(-1, -1), 1);
        active.put(ChunkPos.asLong(0, -1), 2);
        RingChunkStatusTransfer.Change unexpected = (x, z, flags) -> fail("unexpected event");
        RingChunkStatusTransfer.move(active, RingChartShift.NONE, unexpected, unexpected);
        RingChunkStatusTransfer.move(active, new RingChartShift(16, 0),
                (x, z, flags) -> active.remove(ChunkPos.asLong(x, z)),
                (x, z, flags) -> assertEquals(0, active.put(ChunkPos.asLong(x, z), flags)));
        assertEquals(1, active.get(ChunkPos.asLong(0, -1)));
        assertEquals(2, active.get(ChunkPos.asLong(1, -1)));
        assertEquals(2, active.size());
    }
}
