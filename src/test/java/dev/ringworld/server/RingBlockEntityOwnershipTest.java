package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingBlockEntityOwnershipTest {
    @Test
    void preservesExactLiveOrPendingAliasesWithoutMovingCanonicalEntries() {
        BlockPos canonical = new BlockPos(0, 120, -7);
        BlockPos alias = new BlockPos(16_384, 120, -7);

        assertEquals(alias, RingBlockEntityOwnership.saveOrRemovalPosition(
                alias, canonical, true, false));
        assertEquals(alias, RingBlockEntityOwnership.saveOrRemovalPosition(
                alias, canonical, false, true));
        assertEquals(alias, RingBlockEntityOwnership.saveOrRemovalPosition(
                alias, canonical, true, true));
        assertEquals(canonical, RingBlockEntityOwnership.saveOrRemovalPosition(
                alias, canonical, false, false));
        assertEquals(canonical, RingBlockEntityOwnership.saveOrRemovalPosition(
                canonical, canonical, true, true));
    }

    @Test
    void repairsPositiveAndNegativeAliasesOnlyInsideTheirOwner() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        BlockPos target = new BlockPos(18, 68, -1);
        for (int offset : new int[]{-4096, -2048, 2048, 4096}) {
            BlockPos saved = target.offset(offset, 0, 0);
            assertEquals(target, RingBlockEntityOwnership.repairTarget(saved, geometry, 1, -1));
            assertEquals(saved, RingBlockEntityOwnership.repairTarget(saved, geometry, 0, -1));
            assertEquals(saved, RingBlockEntityOwnership.repairTarget(saved, geometry, 1, 0));
        }
    }

    @Test
    void preservesPrivateStorageInItsPhysicalChunk() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        for (int x : new int[]{-1, 2048, -20_481_024, 20_481_032}) {
            BlockPos saved = new BlockPos(x, 128, 20_481_032);
            assertEquals(saved, RingBlockEntityOwnership.repairTarget(
                    saved, geometry, saved.getX() >> 4, saved.getZ() >> 4));
        }
    }

    @Test
    void aToroidalAliasRequiresTheExactDestinationChunkOnBothAxes() {
        var torus = new RingGeometry(128, 2048).netherTorus();
        var key = new BlockPos(17, 111, 32);
        for (int x : new int[]{-2048, 0, 2048}) {
            for (int z : new int[]{-1024, 0, 1024}) {
                var old = key.offset(x, 0, z);
                assertEquals(key, RingBlockEntityOwnership.repairTarget(old, torus, 1, 2));
                assertEquals(old, RingBlockEntityOwnership.repairTarget(old, torus, 1, 3));
                assertEquals(old, RingBlockEntityOwnership.repairTarget(old, torus, 2, 2));
                assertEquals(old, RingBlockEntityOwnership.repairTarget(
                        old, torus, old.getX() >> 4, old.getZ() >> 4));
            }
        }
    }
}
