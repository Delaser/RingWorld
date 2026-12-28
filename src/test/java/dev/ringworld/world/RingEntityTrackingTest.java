package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingEntityTrackingTest {
    @Test
    void vanillaTrackedEntityRemainsEligible() {
        assertTrue(RingEntityTracking.shouldRemainPaired(true, false, false, false));
    }

    @Test
    void pendingCanonicalFoldPreservesExistingPairingInsideWatchWindow() {
        assertTrue(RingEntityTracking.shouldRemainPaired(false, true, true, false));
    }

    @Test
    void pendingChunkCannotStartANewPairing() {
        assertFalse(RingEntityTracking.shouldRemainPaired(false, false, true, false));
    }

    @Test
    void leavingPeriodicWatchWindowRemovesExistingPairing() {
        assertFalse(RingEntityTracking.shouldRemainPaired(false, true, false, false));
    }

    @Test
    void exteriorVoidDoesNotRequireTerrainDeliveryForInitialPairing() {
        assertTrue(RingEntityTracking.shouldRemainPaired(false, false, false, true));
        assertTrue(RingEntityTracking.shouldRemainPaired(false, true, false, true));
    }

    @Test
    void exteriorWatchRemainsBoundedAndPeriodic() {
        assertTrue(RingChunkFilter.isWithinRingDistance(128, 0, 3, 5, -4, 3, 127, 4, true));
        assertTrue(RingChunkTopology.isWithinVanillaDistance(128, 0, 3, 5, 127, 4, true));
        assertFalse(RingChunkTopology.isWithinVanillaDistance(128, 0, 3, 5, 0, 20, true));
        assertFalse(RingChunkTopology.isWithinVanillaDistance(128, 0, 3, 5, 64, 4, true));
        assertTrue(RingChunkFilter.isWithinRingDistance(128, 127, -4, 5, -4, 3, 0, -5, true));
        assertTrue(RingChunkTopology.isWithinVanillaDistance(128, 127, -4, 5, 0, -5, true));
    }

    @Test
    void ridersWithOnlyTheirOwnChangeAlreadyHaveTheFinalList() {
        var driver = new Object();
        var rider = new Object();
        var both = java.util.List.of(driver, rider);
        var one = java.util.List.of(driver);
        assertFalse(RingEntityTracking.needsFinalSeats(one, both, driver));
        assertFalse(RingEntityTracking.needsFinalSeats(one, both, rider));
        assertFalse(RingEntityTracking.needsFinalSeats(both, one, rider));
        assertFalse(RingEntityTracking.needsFinalSeats(one, both, new Object()));
    }

    @Test
    void simultaneousBoardingAndDismountNeedAFinalList() {
        var driver = new Object();
        var rider = new Object();
        var both = java.util.List.of(driver, rider);
        var empty = java.util.List.of();
        assertTrue(RingEntityTracking.needsFinalSeats(empty, both, driver));
        assertTrue(RingEntityTracking.needsFinalSeats(empty, both, rider));
        assertTrue(RingEntityTracking.needsFinalSeats(both, empty, driver));
        assertTrue(RingEntityTracking.needsFinalSeats(both, empty, rider));
    }

    @Test
    void netPassengerCountDoesNotDescribeASwapOrReorder() {
        var a = new Object();
        var b = new Object();
        var c = new Object();
        var next = java.util.List.of(a, b, c);
        assertTrue(RingEntityTracking.needsFinalSeats(java.util.List.of(b, a), next, c));
        assertTrue(RingEntityTracking.needsFinalSeats(java.util.List.of(a, new Object()), next, b));
        assertTrue(RingEntityTracking.needsFinalSeats(java.util.List.of(c), java.util.List.of(b), c));
    }
}
