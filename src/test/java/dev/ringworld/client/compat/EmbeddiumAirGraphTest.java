package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmbeddiumAirGraphTest {
    @Test void requireWholeTranslatedGraphAndReadyColumnsOnBothAxes() {
        var before = new LongOpenHashSet();
        var after = new LongOpenHashSet();
        var sections = new Long2ReferenceOpenHashMap<>();
        var shift = new RingChartShift(65_536, -65_536);
        for (int x = -8; x < 8; ++x) {
            before.add(ChunkPos.asLong(x, -5));
            after.add(ChunkPos.asLong(x + shift.chunkX(), -5 + shift.chunkZ()));
            for (int y = -4; y < 20; ++y) sections.put(SectionPos.asLong(x, y, -5), new Object());
        }
        var ready = after.clone();
        var graph = new EmbeddiumAirGraph(shift, before, after, ready);
        assertTrue(graph.paired(24, sections, -4));
        assertFalse(graph.paired(65, sections, -4));
        long key = after.iterator().nextLong();
        ready.remove(key);
        assertFalse(graph.paired(24, sections, -4));
        ready.add(7L);
        assertFalse(graph.paired(24, sections, -4));
        ready.remove(7L);
        ready.add(key);
        after.remove(key);
        after.add(8L);
        assertFalse(graph.paired(24, sections, -4));
        after.remove(8L);
        after.add(key);
        sections.remove(SectionPos.asLong(-8, -4, -5));
        assertFalse(graph.paired(24, sections, -4));
    }

    @Test void neverMoveWorkingOrReplacedSections() {
        Object empty = new Object(), owner = new Object(), other = new Object();
        assertTrue(EmbeddiumAirGraph.idle(empty, empty, owner, owner, null, null, true));
        assertFalse(EmbeddiumAirGraph.idle(empty, other, owner, owner, null, null, true));
        assertFalse(EmbeddiumAirGraph.idle(empty, empty, other, owner, null, null, true));
        assertFalse(EmbeddiumAirGraph.idle(empty, empty, owner, owner, other, null, true));
        assertFalse(EmbeddiumAirGraph.idle(empty, empty, owner, owner, null, other, true));
        assertFalse(EmbeddiumAirGraph.idle(empty, empty, owner, owner, null, null, false));
        assertFalse(EmbeddiumAirGraph.idle(empty, empty, null, null, null, null, true));
        assertFalse(EmbeddiumAirGraph.idle(null, null, owner, owner, null, null, true));
    }

    @Test void reconnectMissingLinksOnlyAtEarlierRegionBoundaries() {
        assertTrue(EmbeddiumAirGraph.reconnect(-8, 2, 31));
        assertTrue(EmbeddiumAirGraph.reconnect(-1, 2, 31));
        assertTrue(EmbeddiumAirGraph.reconnect(2, 0, 31));
        assertTrue(EmbeddiumAirGraph.reconnect(2, 7, 31));
        assertFalse(EmbeddiumAirGraph.reconnect(2, 2, 31));
        assertFalse(EmbeddiumAirGraph.reconnect(-1, 2, 63));
    }
}
