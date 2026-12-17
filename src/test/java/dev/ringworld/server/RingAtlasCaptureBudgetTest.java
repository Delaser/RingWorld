package dev.ringworld.server;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingAtlasCaptureBudgetTest {
    @Test void stopsBeforeAnotherChunkWhenTheTimeBudgetIsUsed() {
        assertTrue(RingAtlasCaptureBudget.allows(1, 4, 1_999_999));
        assertFalse(RingAtlasCaptureBudget.allows(1, 4, 2_000_000));
        assertFalse(RingAtlasCaptureBudget.allows(2, 4, 20_000_000));
    }

    @Test void alwaysMakesOneChunkOfProgressButCapsEvenAnEightRequestOverride() {
        assertTrue(RingAtlasCaptureBudget.allows(0, 1, 20_000_000));
        assertFalse(RingAtlasCaptureBudget.allows(1, 1, 0));
        assertTrue(RingAtlasCaptureBudget.allows(3, 8, 0));
        assertFalse(RingAtlasCaptureBudget.allows(4, 8, 0));
    }

    @Test void captureCeilingFollowsTickPressureAndSlowRecovery() {
        var policy = new RingAtlasAdaptiveConcurrency();
        assertTrue(RingAtlasCaptureBudget.allows(3, policy.limit(), 0));
        policy.observe(0, 45, -1, -1);
        policy.observe(1_000_000_000L, 45, -1, -1);
        assertTrue(RingAtlasCaptureBudget.allows(1, policy.limit(), 0));
        assertFalse(RingAtlasCaptureBudget.allows(2, policy.limit(), 0));
        policy.observe(2_000_000_000L, 100, -1, -1);
        assertFalse(RingAtlasCaptureBudget.allows(1, policy.limit(), 0));
        for (long second = 3; second < 13; second++) policy.observe(second * 1_000_000_000L, 5, -1, -1);
        assertTrue(RingAtlasCaptureBudget.allows(1, policy.limit(), 0));
        assertFalse(RingAtlasCaptureBudget.allows(2, policy.limit(), 0));
    }

    @Test void integratedFramePressureAlsoReducesCaptureAndAutoResetsTheCeiling() {
        var policy = new RingAtlasAdaptiveConcurrency();
        policy.observe(0, 5, 20, 60);
        assertFalse(RingAtlasCaptureBudget.allows(1, policy.limit(), 0));
        policy.useAutomatic();
        assertTrue(RingAtlasCaptureBudget.allows(3, policy.limit(), 0));
    }

    @Test void onlyUsesTheRemainderOfTheSameTickAndNeverNests() {
        var budget = new RingAtlasCaptureBudget();
        assertFalse(budget.enterIdle(0, 4, 30_000_000));
        budget.afterTickCapture(17, 1, 200_000);
        assertFalse(budget.enterIdle(16, 4, 30_000_000));
        assertFalse(budget.enterIdle(17, 4, 5_999_999));
        assertTrue(budget.enterIdle(17, 4, 6_000_000));
        assertFalse(budget.enterIdle(17, 4, 30_000_000));
        budget.leaveIdle(2, 1_000_000);
        assertEquals(2, budget.captured());
        assertEquals(1_200_000, budget.spent());
        assertFalse(budget.enterIdle(17, 2, 30_000_000));
        assertTrue(budget.enterIdle(17, 4, 12_000_000));
        budget.leaveIdle(3, 800_000);
        assertFalse(budget.enterIdle(17, 4, 30_000_000));
        budget.afterTickCapture(18, 0, RingAtlasCaptureBudget.NANOS);
        assertFalse(budget.enterIdle(18, 4, 30_000_000));
        budget.afterTickCapture(19, 0, 0);
        assertTrue(budget.enterIdle(19, 4, 30_000_000));
        budget.leaveIdle(1, 10_000_000);
        assertFalse(budget.enterIdle(19, 4, 30_000_000));
    }

    @Test void idleCompletionsRespectFixedLimitsAndTheAbsoluteCeiling() {
        for (int limit : new int[]{1, 2, 4, 8}) {
            var budget = new RingAtlasCaptureBudget();
            budget.afterTickCapture(1, 0, 0);
            for (int i = 1; i <= Math.min(limit, 4); ++i) {
                assertTrue(budget.enterIdle(1, limit, 25_000_000));
                budget.leaveIdle(i, 100_000);
            }
            assertFalse(budget.enterIdle(1, limit, 25_000_000));
        }
    }
}
