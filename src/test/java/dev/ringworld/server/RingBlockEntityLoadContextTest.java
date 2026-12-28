package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RingBlockEntityLoadContextTest {
    @Test
    void exposesGeometryOnlyInsideTheActiveCallback() {
        RingGeometry geometry = new RingGeometry(416, 2_048);

        assertNull(RingBlockEntityLoadContext.activeGeometryOrNull());
        RingBlockEntityLoadContext.withGeometry(geometry, () ->
                assertSame(geometry, RingBlockEntityLoadContext.activeGeometryOrNull()));
        assertNull(RingBlockEntityLoadContext.activeGeometryOrNull());
    }

    @Test
    void nestedCallbacksRestoreTheOuterGeometry() {
        RingGeometry outer = new RingGeometry(416, 2_048);
        RingGeometry inner = new RingGeometry(256, 16_384);

        RingBlockEntityLoadContext.withGeometry(outer, () -> {
            assertSame(outer, RingBlockEntityLoadContext.activeGeometryOrNull());
            RingBlockEntityLoadContext.withGeometry(inner, () ->
                    assertSame(inner, RingBlockEntityLoadContext.activeGeometryOrNull()));
            assertSame(outer, RingBlockEntityLoadContext.activeGeometryOrNull());
        });
        assertNull(RingBlockEntityLoadContext.activeGeometryOrNull());
    }

    @Test
    void exceptionalExitClearsAndRestoresContexts() {
        RingGeometry outer = new RingGeometry(416, 2_048);
        RingGeometry inner = new RingGeometry(256, 16_384);

        RingBlockEntityLoadContext.withGeometry(outer, () -> {
            assertThrows(IllegalStateException.class, () ->
                    RingBlockEntityLoadContext.withGeometry(inner, () -> {
                        assertSame(inner, RingBlockEntityLoadContext.activeGeometryOrNull());
                        throw new IllegalStateException("fixture");
                    }));
            assertSame(outer, RingBlockEntityLoadContext.activeGeometryOrNull());
        });

        assertThrows(IllegalStateException.class, () ->
                RingBlockEntityLoadContext.withGeometry(outer, () -> {
                    throw new IllegalStateException("fixture");
                }));
        assertNull(RingBlockEntityLoadContext.activeGeometryOrNull());
    }

    @Test
    void restoresOnlyPeriodicAliasesOwnedByTheCanonicalChunk() {
        RingGeometry geometry = new RingGeometry(256, 16_384);
        assertEquals(new BlockPos(16_388, 120, 4), restore(
                geometry, 0, 16_388, 120, 4, new BlockPos(4, 120, 4)));
        assertEquals(new BlockPos(-1, 120, 4), restore(
                geometry, 0, -1, 120, 4, new BlockPos(16_383, 120, 4)));
        assertEquals(new BlockPos(4, 120, 4), restore(
                geometry, 0, 4, 120, 4, new BlockPos(4, 120, 4)));
        assertEquals(new BlockPos(4, 120, 20), restore(
                geometry, 0, 16_388, 120, 20, new BlockPos(4, 120, 20)));
    }

    @Test
    void torusKeepsBothInventoriesAddressableInEitherLoadOrder() {
        var torus = new RingGeometry(128, 2_048).netherTorus();
        var owner = new ChunkPos(1, 2);
        var key = new BlockPos(17, 72, 33);
        var canonical = tag(key);
        canonical.putInt("count", 2);
        for (int dx : new int[]{-2_048, 0, 4_096}) {
            for (int dz : new int[]{-2_048, 1_024}) {
                var alias = key.offset(dx, 0, dz);
                var alternate = tag(alias);
                alternate.putInt("count", 7);
                for (boolean aliasFirst : new boolean[]{true, false}) {
                    CompoundTag[] entries = aliasFirst ? new CompoundTag[]{alternate, canonical}
                                                       : new CompoundTag[]{canonical, alternate};
                    var records = new HashMap<BlockPos, CompoundTag>();
                    RingBlockEntityLoadContext.withGeometry(torus, () -> {
                        for (var entry : entries) {
                            records.put(RingBlockEntityLoadContext.restoreSavedAlias(owner, entry, key), entry);
                        }
                    });
                    assertEquals(2, records.size());
                    assertEquals(2, records.get(key).getIntOr("count", 0));
                    var target = RingBlockEntityOwnership.repairTarget(alias, torus, owner.x(), owner.z());
                    assertEquals(key, target);
                    for (boolean pending : new boolean[]{true, false}) {
                        var save = RingBlockEntityOwnership.saveOrRemovalPosition(alias, target, !pending, pending);
                        assertEquals(7, records.get(save).getIntOr("count", 0));
                    }
                }
            }
        }
    }

    @Test
    void leavesNonPeriodicAndUnrelatedVanillaRepairsAlone() {
        var ring = new RingGeometry(128, 2_048);
        var owner = new ChunkPos(1, 2);
        var key = new BlockPos(17, 72, 33);
        var raw = tag(key.offset(-2_048, 0, 1_024));
        assertSame(key, RingBlockEntityLoadContext.restoreSavedAlias(owner, raw, key));
        RingBlockEntityLoadContext.withGeometry(ring, () ->
                assertSame(key, RingBlockEntityLoadContext.restoreSavedAlias(owner, raw, key)));
        RingBlockEntityLoadContext.withGeometry(ring.netherTorus(), () -> {
            assertSame(key, RingBlockEntityLoadContext.restoreSavedAlias(new ChunkPos(2, 2), raw, key));
            assertSame(key, RingBlockEntityLoadContext.restoreSavedAlias(new ChunkPos(1, 3), raw, key));
            assertSame(key, RingBlockEntityLoadContext.restoreSavedAlias(owner, tag(key.offset(1, 0, 1_024)), key));
            assertSame(key, RingBlockEntityLoadContext.restoreSavedAlias(owner, tag(key.offset(0, -1, 1_024)), key));
            var missingX = new CompoundTag();
            missingX.putInt("y", 72);
            missingX.putInt("z", 1_057);
            var atZero = new BlockPos(0, 72, 33);
            assertSame(atZero, RingBlockEntityLoadContext.restoreSavedAlias(new ChunkPos(0, 2), missingX, atZero));
        });
    }

    private static BlockPos restore(RingGeometry geometry, int ownerChunkZ,
                                    int x, int y, int z, BlockPos vanilla) {
        var owner = new ChunkPos(vanilla.getX() >> 4, ownerChunkZ);
        return RingBlockEntityLoadContext.restoreSavedAlias(geometry, owner, tag(new BlockPos(x, y, z)), vanilla);
    }

    private static CompoundTag tag(BlockPos key) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", key.getX());
        tag.putInt("y", key.getY());
        tag.putInt("z", key.getZ());
        return tag;
    }
}
