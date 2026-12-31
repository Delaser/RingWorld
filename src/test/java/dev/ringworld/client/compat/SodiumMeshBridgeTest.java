package dev.ringworld.client.compat;

import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.junit.jupiter.api.Assertions.*;

class SodiumMeshBridgeTest {
    @Test void retireEachRegionBeforeInstallingItsImageWithoutDrainingTheView() {
        for (var shift : new RingChartShift[]{new RingChartShift(65_536, 0),
                new RingChartShift(0, -65_536), new RingChartShift(-65_536, 65_536)}) {
            var old = new LongArrayList();
            var next = new LongArrayList();
            for (int x = -17; x <= 16; ++x) {
                for (int z = -11; z <= 12; ++z) {
                    if (x != -17) old.add(ChunkPos.asLong(x, z));
                    if (x != 16) next.add(ChunkPos.asLong(x + shift.chunkX(), z + shift.chunkZ()));
                }
            }
            var remaining = new LongOpenHashSet(old);
            var restored = new LongOpenHashSet();
            SodiumMeshBridge.transfer(shift, old, next, removed -> {
                assertTrue(removed.size() <= 64);
                removed.forEach((long key) -> assertTrue(remaining.remove(key)));
                assertTrue(remaining.size() + restored.size() >= old.size() - 64 - 24);
            }, added -> {
                assertTrue(added.size() <= 64);
                added.forEach((long key) -> {
                    int x = ((int) key - shift.chunkX()) & ~7;
                    int z = ((int) (key >> 32) - shift.chunkZ()) & ~7;
                    for (int i = 0; i < 64; ++i) {
                        assertFalse(remaining.contains(ChunkPos.asLong(x + (i & 7), z + (i >> 3))));
                    }
                    assertTrue(restored.add(key));
                });
            });
            assertTrue(remaining.isEmpty());
            assertEquals(new LongOpenHashSet(next), restored);
        }
    }

    @Test void preserveOriginalDispatchWhenOldAndNewViewsTouch() {
        var old = new LongArrayList();
        var next = new LongArrayList();
        for (int i = 0; i < 128; i++) {
            old.add(ChunkPos.asLong(i, 0));
            next.add(ChunkPos.asLong(i + 128, 0));
        }
        var callbacks = new java.util.ArrayList<String>();
        SodiumMeshBridge.transfer(new RingChartShift(2048, 0), old, next,
                keys -> { assertSame(old, keys); callbacks.add("remove"); },
                keys -> { assertSame(next, keys); callbacks.add("add"); });
        assertEquals(java.util.List.of("remove", "add"), callbacks);
    }

    @Test void requireSameResidentReadyOwnerAndNonemptyReplacement() {
        Object chunk = new Object();
        assertTrue(SodiumMeshBridge.keep(chunk, chunk, true, false));
        assertFalse(SodiumMeshBridge.keep(chunk, new Object(), true, false));
        assertFalse(SodiumMeshBridge.keep(chunk, null, true, false));
        assertFalse(SodiumMeshBridge.keep(chunk, chunk, false, false));
        assertFalse(SodiumMeshBridge.keep(chunk, chunk, true, true));
        assertFalse(SodiumMeshBridge.keep(null, null, true, false));
        assertNull(SodiumMeshBridge.retain(null)); // ordinary removals always free their slot
    }

    @Test void unalignedCustomRingCannotReuseStorage() {
        assertTrue(SodiumMeshBridge.aligned(new RingChartShift(-65_536, 128)));
        assertFalse(SodiumMeshBridge.aligned(new RingChartShift(65_536, -16)));
        assertFalse(SodiumMeshBridge.aligned(new RingChartShift(32, 0)));
        assertFalse(SodiumMeshBridge.aligned(RingChartShift.NONE));
    }

    @Test void regionKeysFollowRepeatedShiftsBothWaysAndResetWithTheirManager() {
        var index = new SodiumMeshBridge.Keys();
        var forward = new RingChartShift(65_536, -131_072);
        var reverse = new RingChartShift(-65_536, 131_072);
        long old = SectionPos.asLong(-16, -2, 1);
        for (int i = 1; i <= 20_000; ++i) {
            Object batch = new Object();
            index.translate(batch, forward);
            index.translate(batch, forward);
            long next = SectionPos.asLong(-16 + i * 512, -2, 1 - i * 1024);
            assertEquals(old, index.key(next));
            assertNotEquals(old, index.key(next + 1));
        }
        assertEquals(old, new SodiumMeshBridge.Keys().key(old));
        for (int i = 1; i <= 20_000; ++i) index.translate(new Object(), reverse);
        assertEquals(old, index.key(old));
    }

    @Test void anUnclaimedPairReleasesEveryDeferredSlot() {
        var slot = new SodiumMeshBridge.Slot(new Object());
        var released = new java.util.ArrayList<Integer>();
        slot.defer(() -> released.add(1));
        slot.defer(() -> released.add(2));
        slot.discard();
        assertEquals(java.util.List.of(1, 2), released);
        SodiumMeshBridge.reset();
        assertFalse(SodiumMeshBridge.consumeInstalled());
    }

    @Test void absentLayoutLeavesTheSynchronousPathAvailable() {
        assertFalse(SodiumMeshLayout.supports(new ClassLoader(null) { }));
    }

    @Test void fabricAndForgeHandoffPrecedesImmediateFlagConsumption() {
        assertTrue(SodiumMeshLayout.isClientLevel("Lnet/minecraft/class_638;"));
        assertTrue(SodiumMeshLayout.isClientLevel("Lnet/minecraft/client/multiplayer/ClientLevel;"));
        assertFalse(SodiumMeshLayout.isClientLevel("Lnet/minecraft/world/level/Level;"));
        String manager = "me/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager";
        var method = new MethodNode();
        var body = method.instructions;
        body.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "renderer", "processChunkEvents", "()V"));
        body.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "renderer", "reload", "()V"));
        var flag = new VarInsnNode(Opcodes.ILOAD, 5);
        body.add(flag);
        body.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, manager, "updateChunks", "(Z)V"));
        assertTrue(SodiumMeshLayout.transfersBeforeBuild(method, "renderer"));
        body.insertBefore(flag, new MethodInsnNode(Opcodes.INVOKEVIRTUAL, manager, "runAsyncTasks", "()V"));
        assertTrue(SodiumMeshLayout.transfersBeforeBuild(method, "renderer"));
        body.insert(new VarInsnNode(Opcodes.ILOAD, 5));
        assertFalse(SodiumMeshLayout.transfersBeforeBuild(method, "renderer"));
    }
}
