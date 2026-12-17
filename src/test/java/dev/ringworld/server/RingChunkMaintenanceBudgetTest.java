package dev.ringworld.server;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingChunkMaintenanceBudgetTest {
    @Test void vanillaEagerSaveLimitStillBoundsOrdinaryCleanup() {
        assertTrue(RingChunkMaintenanceBudget.acceptsWork(0));
        assertFalse(RingChunkMaintenanceBudget.acceptsWork(4096));
        assertFalse(RingChunkMaintenanceBudget.acceptsWork(128));
        assertTrue(RingChunkMaintenanceBudget.acceptsWork(127));
    }

    @Test void slowStorageThrottlesSpeculationOnlyWhenBothSignalsAreHigh() {
        assertTrue(RingChunkMaintenanceBudget.canPregenerate(128, 0));
        assertTrue(RingChunkMaintenanceBudget.canPregenerate(128, 383));
        assertTrue(RingChunkMaintenanceBudget.canPregenerate(95, 8192));
        assertFalse(RingChunkMaintenanceBudget.canPregenerate(96, 384));
        assertFalse(RingChunkMaintenanceBudget.canPregenerate(128, 8192));
        assertFalse(RingChunkMaintenanceBudget.canPregenerate(8192, Long.MAX_VALUE));
    }

    @Test void repeatedCallbacksHaveTheirOwnLimitWithoutWeakeningHolderPressure() {
        assertEquals(384, RingChunkMaintenanceBudget.unloadPressure(5, 379, 20));
        assertEquals(383, RingChunkMaintenanceBudget.unloadPressure(0, 0, 3071));
        assertEquals(384, RingChunkMaintenanceBudget.unloadPressure(0, 14, 3072));
        assertEquals(384, RingChunkMaintenanceBudget.unloadPressure(384, 0, 0));
        assertEquals(2L * Integer.MAX_VALUE,
                RingChunkMaintenanceBudget.unloadPressure(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));
    }

    @Test void ordinaryWorkStaysSmallUntilTheVanillaBacklogThreshold() {
        var ordinary = RingChunkMaintenanceBudget.select(2000, 20, 100);
        assertEquals(2_000_000L, ordinary.nanos());
        assertEquals(16, ordinary.saves());
        assertEquals(8_000_000L, RingChunkMaintenanceBudget.select(2001, 20, 100).nanos());
    }
    @Test void aLargeTransitionGetsBoundedCleanupBeforeHeapFills() {
        var pressure = RingChunkMaintenanceBudget.select(8192, 20, 100);
        assertEquals(20_000_000L, pressure.nanos());
        assertEquals(128, pressure.saves());
        assertEquals(16384, pressure.tasks());
    }
    @Test void memoryPressureBoostsEvenASmallQueueWithoutChangingHeapSettings() {
        assertEquals(8_000_000L, RingChunkMaintenanceBudget.select(1, 80, 100).nanos());
        assertEquals(20_000_000L, RingChunkMaintenanceBudget.select(1, 90, 100).nanos());
        assertEquals(2_000_000L, RingChunkMaintenanceBudget.select(1, 79, 100).nanos());
        assertEquals(2_000_000L, RingChunkMaintenanceBudget.select(0, 0, 0).nanos());
    }
}
