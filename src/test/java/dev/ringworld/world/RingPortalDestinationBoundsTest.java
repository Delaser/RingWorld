package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RingPortalDestinationBoundsTest {
    private static final RingGeometry MEDIUM = new RingGeometry(256, 16_384);
    private static final RingGeometry SMALL = new RingGeometry(128, 2_048);

    @Test
    void canonicalArrivalKeepsFractionalOverworldPositionAndFiniteZ() {
        var arrival = RingPortalDestinationBounds.canonicalArrival(SMALL, new Vec3(-9.5, 96.125, -5.5));
        assertEquals(new Vec3(2038.5, 96.125, -5.5), arrival);
        assertSame(arrival, RingPortalDestinationBounds.canonicalArrival(SMALL, arrival));
        assertEquals(new Vec3(0.5, 92, 0), RingPortalDestinationBounds.canonicalArrival(
                SMALL, new Vec3(2048.5, 92, 0)));
    }

    @Test
    void canonicalArrivalWrapsBothAxesAtTorusCorners() {
        var torus = SMALL.netherTorus();
        assertEquals(new Vec3(2047.5, 92, 1023.75), RingPortalDestinationBounds.canonicalArrival(
                torus, new Vec3(-0.5, 92, -0.25)));
        assertEquals(new Vec3(0, -12.5, 0.125), RingPortalDestinationBounds.canonicalArrival(
                torus, new Vec3(4096, -12.5, 2048.125)));
    }

    @Test
    void wrapsPositiveAndNegativeMultiLapTargetsAfterVanillaScaling() {
        assertEquals(new BlockPos(19, 70, 0),
                RingPortalDestinationBounds.normalizeSearchAnchor(
                        MEDIUM, new BlockPos(16_384 * 4 + 19, 70, 0)));
        assertEquals(new BlockPos(16_377, 70, 0),
                RingPortalDestinationBounds.normalizeSearchAnchor(
                        MEDIUM, new BlockPos(-16_384 * 3 - 7, 70, 0)));
    }

    @Test
    void clampsBothFiniteWidthDirectionsToCreationSafeAnchors() {
        assertEquals(-104, RingPortalDestinationBounds.safeAnchorMinZ(MEDIUM));
        assertEquals(103, RingPortalDestinationBounds.safeAnchorMaxZ(MEDIUM));
        assertEquals(-104, RingPortalDestinationBounds.normalizeSearchAnchor(
                MEDIUM, new BlockPos(0, 80, -50_000)).getZ());
        assertEquals(103, RingPortalDestinationBounds.normalizeSearchAnchor(
                MEDIUM, new BlockPos(0, 80, 50_000)).getZ());
    }

    @Test
    void preservesTargetsAlreadyInsideTheSafeCreationInterval() {
        BlockPos source = new BlockPos(8_192, -12, 37);
        assertEquals(source, RingPortalDestinationBounds.normalizeSearchAnchor(MEDIUM, source));
    }

    @Test
    void safeSmallStillContainsACompleteCreationEnvelope() {
        assertEquals(-40, RingPortalDestinationBounds.safeAnchorMinZ(SMALL));
        assertEquals(39, RingPortalDestinationBounds.safeAnchorMaxZ(SMALL));
        assertTrue(RingPortalDestinationBounds.isSafePortalBlock(SMALL, new BlockPos(0, 70, -56)));
        assertTrue(RingPortalDestinationBounds.isSafePortalBlock(SMALL, new BlockPos(0, 70, 55)));
        assertFalse(RingPortalDestinationBounds.isSafePortalBlock(SMALL, new BlockPos(0, 70, -57)));
        assertFalse(RingPortalDestinationBounds.isSafePortalBlock(SMALL, new BlockPos(0, 70, 56)));
    }

    @Test
    void safePortalAndCreationBoundsUseTheSavedWallThickness() {
        assertEquals(-60, RingPortalDestinationBounds.safePortalMinZ(SMALL, 1));
        assertEquals(59, RingPortalDestinationBounds.safePortalMaxZ(SMALL, 1));
        assertEquals(-44, RingPortalDestinationBounds.safeAnchorMinZ(SMALL, 1));
        assertEquals(43, RingPortalDestinationBounds.safeAnchorMaxZ(SMALL, 1));

        assertEquals(-29, RingPortalDestinationBounds.safePortalMinZ(SMALL, 32));
        assertEquals(28, RingPortalDestinationBounds.safePortalMaxZ(SMALL, 32));
        assertEquals(-13, RingPortalDestinationBounds.safeAnchorMinZ(SMALL, 32));
        assertEquals(12, RingPortalDestinationBounds.safeAnchorMaxZ(SMALL, 32));
        assertEquals(-13, RingPortalDestinationBounds.normalizeSearchAnchor(
                SMALL, new BlockPos(0, 80, -50_000), 32).getZ());
        assertEquals(12, RingPortalDestinationBounds.normalizeSearchAnchor(
                SMALL, new BlockPos(0, 80, 50_000), 32).getZ());
        assertTrue(RingPortalDestinationBounds.isSafePortalBlock(
                SMALL, new BlockPos(0, 70, -29), 32));
        assertFalse(RingPortalDestinationBounds.isSafePortalBlock(
                SMALL, new BlockPos(0, 70, -30), 32));
    }

    @Test
    void lookupKeepsAnExactSafeRimPortalWhileCreationKeepsItsSweepClear() {
        for (int z : List.of(-56, 55)) {
            var target = new BlockPos(2048, 70, z);
            var portal = new BlockPos(0, 70, z);
            var lookup = RingPortalDestinationBounds.existingPortalAnchor(SMALL, target, 5);
            var creation = RingPortalDestinationBounds.normalizeSearchAnchor(SMALL, target, 5);
            assertEquals(portal, lookup);
            assertEquals(0.0, RingPortalDestinationBounds.periodicDistanceSquared(SMALL, lookup, portal));
            assertEquals(256.0, RingPortalDestinationBounds.periodicDistanceSquared(SMALL, lookup, creation));
        }
    }

    @Test
    void periodicQueriesExposeBothCanonicalSidesOfTheSeam() {
        BlockPos anchor = new BlockPos(2, 70, 0);
        assertEquals(List.of(
                        new BlockPos(2, 70, 0),
                        new BlockPos(2 - 16_384, 70, 0),
                        new BlockPos(2 + 16_384, 70, 0)),
                RingPortalDestinationBounds.periodicQueryAnchors(MEDIUM, anchor));
        assertEquals(9.0, RingPortalDestinationBounds.periodicDistanceSquared(
                MEDIUM, anchor, new BlockPos(16_383, 70, 0)));
    }

}
