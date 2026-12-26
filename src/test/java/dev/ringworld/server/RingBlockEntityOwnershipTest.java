package dev.ringworld.server;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingBlockEntityOwnershipTest {
    @Test
    void onlyRepairsKeysInsideTheLoadedChunk() {
        BlockPos target = new BlockPos(0, 120, -7);
        assertTrue(RingBlockEntityOwnership.ownsRepairTarget(0, -1, target));
        assertFalse(RingBlockEntityOwnership.ownsRepairTarget(0, 0, target));
        assertFalse(RingBlockEntityOwnership.ownsRepairTarget(1, -1, target));
    }

    @Test
    void wrappedBarrelIsNotOwnedByTheShipyardChunk() {
        BlockPos wrapped = new BlockPos(0, 128, 12_290_047);
        assertFalse(RingBlockEntityOwnership.ownsRepairTarget(-1_791_872, 768_127, wrapped));
        assertTrue(RingBlockEntityOwnership.ownsRepairTarget(0, 768_127, wrapped));
    }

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
}
