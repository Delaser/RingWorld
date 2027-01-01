package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SodiumAirGraphTest {
    @Test void moveOnlyTheObservedNodeAndNeverOverwriteAnOccupiedTarget() {
        var sections = new Long2ReferenceOpenHashMap<Object>();
        var air = new String("air");
        Object neighbor = new Object();
        long from = SectionPos.asLong(0, 0, 0);
        long to = SectionPos.asLong(-3072, 0, 1536);
        sections.put(from, air);
        sections.put(to, neighbor);
        assertFalse(SodiumAirGraph.moveKey(sections, from, to, air));
        assertSame(air, sections.get(from));
        assertSame(neighbor, sections.remove(to));
        assertFalse(SodiumAirGraph.moveKey(sections, from, to, new String("air")));
        assertFalse(SodiumAirGraph.moveKey(sections, from, from, air));
        assertTrue(SodiumAirGraph.moveKey(sections, from, to, air));
        assertEquals(1, sections.size());
        assertFalse(sections.containsKey(from));
        assertSame(air, sections.get(to));
        assertTrue(SodiumAirGraph.moveKey(sections, to, from, air));
        assertSame(air, sections.get(from));
    }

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
        var graph = new SodiumAirGraph(shift, before, after, ready);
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

    @Test void requireUntouchedAirWithTheExactResidentOwner() {
        Object empty = new Object(), owner = new Object(), region = new Object();
        assertTrue(SodiumAirGraph.idle(empty, empty, owner, owner, -1, region, true));
        assertFalse(SodiumAirGraph.idle(empty, owner, owner, owner, -1, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, region, owner, -1, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, -1, null, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, -1, region, false));
        assertFalse(SodiumAirGraph.idle(empty, empty, null, null, -1, region, true));
        assertFalse(SodiumAirGraph.idle(null, null, owner, owner, -1, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, 0, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, 100, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, Integer.MIN_VALUE, region, true));
    }

    @Test void reconnectMissingLinksOnlyAtEarlierRegionBoundaries() {
        assertTrue(SodiumAirGraph.reconnect(-8, 2, 31));
        assertTrue(SodiumAirGraph.reconnect(-1, 2, 31));
        assertTrue(SodiumAirGraph.reconnect(2, 0, 31));
        assertTrue(SodiumAirGraph.reconnect(2, 7, 31));
        assertFalse(SodiumAirGraph.reconnect(2, 2, 31));
        assertFalse(SodiumAirGraph.reconnect(-1, 2, 63));
    }
}
