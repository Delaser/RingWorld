package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

class SodiumAirGraphTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrapChunkStatus() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void requireWholeTranslatedGraphAndReadyColumnsOnBothAxes() {
        var before = new LongOpenHashSet();
        var after = new LongOpenHashSet();
        var sections = new Long2ReferenceOpenHashMap<>();
        var shift = new RingChartShift(65_536, -65_536);
        for (int x = -8; x < 8; ++x) {
            before.add(ChunkPos.pack(x, -5));
            after.add(ChunkPos.pack(x + shift.chunkX(), -5 + shift.chunkZ()));
            for (int y = -4; y < 20; ++y) sections.put(SectionPos.asLong(x, y, -5), new Object());
        }
        var ready = after.clone();
        var graph = new SodiumAirGraph(shift, before, after, ready);
        assertTrue(graph.paired(24, sections, -4));
        assertFalse(graph.paired(65, sections, -4));
        for (int y = -4; y < 20; ++y) sections.remove(SectionPos.asLong(7, y, -5));
        assertTrue(graph.paired(24, sections, -4)); // a whole column is still awaiting its first add
        sections.put(SectionPos.asLong(7, -3, -5), new Object());
        assertFalse(graph.paired(24, sections, -4)); // partial column
        for (int y = -4; y < 20; ++y) sections.put(SectionPos.asLong(7, y, -5), new Object());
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
        sections.remove(SectionPos.asLong(-8, 17, -5));
        sections.put(SectionPos.asLong(11, 17, -5), new Object());
        assertFalse(graph.paired(24, sections, -4)); // size still matches
        sections.remove(SectionPos.asLong(-8, -4, -5));
        assertFalse(graph.paired(24, sections, -4));
    }

    @Test void requireUntouchedAirWithTheExactResidentOwner() {
        Object empty = new Object(), owner = new Object(), region = new Object();
        assertTrue(SodiumAirGraph.idle(empty, empty, owner, owner, 0, region, true));
        assertFalse(SodiumAirGraph.idle(empty, owner, owner, owner, 0, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, region, owner, 0, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, 0, null, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, 0, region, false));
        assertFalse(SodiumAirGraph.idle(empty, empty, null, null, 0, region, true));
        assertFalse(SodiumAirGraph.idle(null, null, owner, owner, 0, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, 8, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, 100, region, true));
        assertFalse(SodiumAirGraph.idle(empty, empty, owner, owner, Integer.MIN_VALUE, region, true));
    }

    @Test void storageChangesDisableOnlyTheAirAdapter() {
        var queue = new ClassNode();
        String longs = "Lit/unimi/dsi/fastutil/longs/";
        for (String name : new String[] { "sections", "queuedPuts", "queuedRemovals" }) {
            var type = name.equals("queuedRemovals") ? "LongSet;" : "Long2ReferenceMap;";
            queue.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, name, longs + type, null, null));
        }
        queue.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "isQueueing", "Z", null, null));
        for (String name : new String[] { "startSafeReadPhase", "endSafeReadPhase" }) {
            queue.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, name, "()V", null, null));
        }
        assertTrue(SodiumMeshLayout.queueLayout(queue));
        for (var field : queue.fields) {
            field.access |= Opcodes.ACC_STATIC;
            assertFalse(SodiumMeshLayout.queueLayout(queue));
            field.access &= ~Opcodes.ACC_STATIC;
        }
        queue.methods.removeFirst();
        assertFalse(SodiumMeshLayout.queueLayout(queue));
        assertFalse(SodiumMeshLayout.airGraph(new ClassLoader(null) { }));
    }

    @Test void airMetadataRequiresSetEventsAndStaticTypedEmptySentinel() {
        var tracker = new ClassNode();
        var info = new ClassNode();
        String set = "Lit/unimi/dsi/fastutil/longs/LongSet;";
        for (String name : new String[] { "loadQueue", "unloadQueue" }) {
            tracker.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, name, set, null, null));
        }
        var empty = new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "EMPTY",
                "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/BuiltSectionInfo;", null, null);
        info.fields.add(empty);
        assertTrue(SodiumMeshLayout.airMetadata(tracker, info));
        for (var field : tracker.fields) {
            field.desc = "Lit/unimi/dsi/fastutil/longs/LongArrayList;";
            assertFalse(SodiumMeshLayout.airMetadata(tracker, info));
            field.desc = set;
        }
        empty.access &= ~Opcodes.ACC_STATIC;
        assertFalse(SodiumMeshLayout.airMetadata(tracker, info));
        empty.access |= Opcodes.ACC_STATIC;
        empty.desc = "Ljava/lang/Object;";
        assertFalse(SodiumMeshLayout.airMetadata(tracker, info));
    }

    @Test void cannotTranslateAnActiveOrUnflushedTable() {
        for (int mask = 0; mask < 8; mask++) {
            assertEquals(mask == 0, SodiumAirGraph.available(
                    (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0));
        }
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
