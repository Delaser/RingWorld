package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RingCreate610TrackTargetingRelationshipTest {
    private static final RingGeometry GEOMETRY = new RingGeometry(256, 2_048);

    @Test
    void normalRelationshipRetainsCanonicalIdentityAndLocalCurveKey() {
        BlockPos selected = new BlockPos(400, 80, 12);
        BlockPos bezier = new BlockPos(408, 80, 14);
        var relationship = new RingCreate610TrackTargetingRelationship(selected, bezier);
        var image = relationship.presentationImage(404.0, GEOMETRY);

        assertSame(relationship, image);
        assertEquals(new BlockPos(8, 0, 2),
                image.bezierTarget().subtract(image.selectedOwner()));
    }

    @Test
    void highPositiveSeamKeepsOwnerAndBezierInOneCompactImage() {
        var relationship = new RingCreate610TrackTargetingRelationship(
                new BlockPos(2_044, 80, 12), new BlockPos(4, 81, 15));
        var image = relationship.presentationImage(2_050.0, GEOMETRY);

        assertEquals(new BlockPos(2_044, 80, 12), image.selectedOwner());
        assertEquals(new BlockPos(2_052, 81, 15), image.bezierTarget());
        assertEquals(new BlockPos(8, 1, 3),
                image.bezierTarget().subtract(image.selectedOwner()));
    }

    @Test
    void lowNegativeSeamKeepsOwnerAndBezierInOneCompactImage() {
        var relationship = new RingCreate610TrackTargetingRelationship(
                new BlockPos(4, 80, 12), new BlockPos(2_044, 79, 9));
        var image = relationship.presentationImage(-3.0, GEOMETRY);

        assertEquals(new BlockPos(4, 80, 12), image.selectedOwner());
        assertEquals(new BlockPos(-4, 79, 9), image.bezierTarget());
        assertEquals(new BlockPos(-8, -1, -3),
                image.bezierTarget().subtract(image.selectedOwner()));
    }

    @Test
    void packetAliasesCanonicalizeBeforeACompactImageIsSelected() {
        var canonical = RingCreate610TrackTargetingRelationship.canonicalOwnership(
                new BlockPos(2_044 + 2 * 2_048, 80, 12),
                new BlockPos(4 + 3 * 2_048, 81, 15), GEOMETRY);
        assertEquals(new BlockPos(2_044, 80, 12), canonical.selectedOwner());
        assertEquals(new BlockPos(4, 81, 15), canonical.bezierTarget());
        assertEquals(new BlockPos(8, 1, 3), canonical.presentationImage(2_050, GEOMETRY)
                .bezierTarget().subtract(
                        canonical.presentationImage(2_050, GEOMETRY).selectedOwner()));
    }

    @Test
    void receiverOrdinalsResolveOnlyMembersOfTheSameRelationship() {
        BlockPos selected = new BlockPos(2_044, 80, 12);
        BlockPos bezier = new BlockPos(4, 81, 15);
        var relationship = new RingCreate610TrackTargetingRelationship(selected, bezier);
        assertEquals(2_044,
                relationship.projectedReceiver(selected, 2_050, GEOMETRY).getX());
        assertEquals(2_052,
                relationship.projectedReceiver(bezier, 2_050, GEOMETRY).getX());
        assertThrows(IllegalStateException.class, () -> relationship.projectedReceiver(
                new BlockPos(90, 80, 12), 2_050, GEOMETRY));
    }

    @Test
    void exactHalfTieUsesTheSingleTopologyOwnerAndPreservesTheCurvePair() {
        var relationship = new RingCreate610TrackTargetingRelationship(
                BlockPos.ZERO, new BlockPos(1_024, 0, 0));
        var image = relationship.presentationImage(1_024.0, GEOMETRY);
        assertEquals(0, image.selectedOwner().getX());
        assertEquals(1_024, image.bezierTarget().getX());
    }

    @Test
    void sideGatesAreOrderIndependentBecauseExactlyOneWrapperProjects() {
        var canonical = new RingCreate610TrackTargetingRelationship(
                new BlockPos(2_044, 80, 12), new BlockPos(4, 81, 15));
        var expected = canonical.presentationImage(2_050, GEOMETRY);

        // Physical-client order is unspecified. The common wrapper is active
        // only for logical server calls and the client wrapper only for client calls.
        assertEquals(expected, applyClient(applyCommon(canonical, true), true));
        assertEquals(expected, applyCommon(applyClient(canonical, true), true));
        assertEquals(expected, applyClient(applyCommon(canonical, false), false));
        assertEquals(expected, applyCommon(applyClient(canonical, false), false));
    }

    @Test
    void canonicalOwnershipRejectsIncompleteOrPresentationStateWhenRequired() {
        assertThrows(IllegalArgumentException.class,
                () -> RingCreate610TrackTargetingRelationship.canonicalOwnership(
                        null, BlockPos.ZERO, GEOMETRY));
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackTargetingRelationship.requireCanonical(
                        new BlockPos(2_048, 80, 0), GEOMETRY, "selected owner"));
    }

    @Test
    void normalBezierLookupKeyIsUnchangedAndIdempotent() {
        BlockPos owner = new BlockPos(400, 80, 12);
        BlockPos target = new BlockPos(408, 81, 15);
        BlockPos canonical = RingCreate610TrackTargetingRelationship
                .canonicalBezierLookupKey(owner, target, GEOMETRY);
        BlockPos presentation = RingCreate610TrackTargetingRelationship
                .presentationBezierLookupKey(owner, target, GEOMETRY);

        assertSame(target, canonical);
        assertSame(target, presentation);
        assertSame(canonical, RingCreate610TrackTargetingRelationship
                .canonicalBezierLookupKey(owner, canonical, GEOMETRY));
    }

    @Test
    void highBezierLookupUsesCanonicalServerAndCompactClientKeys() {
        BlockPos canonicalOwner = new BlockPos(2_044, 120, 80);
        BlockPos reconstructedTarget = new BlockPos(2_052, 120, 88);
        BlockPos compactAliasOwner = new BlockPos(-4, 120, 80);
        BlockPos canonicalTarget = new BlockPos(4, 120, 88);

        assertEquals(canonicalTarget,
                RingCreate610TrackTargetingRelationship.canonicalBezierLookupKey(
                        canonicalOwner, reconstructedTarget, GEOMETRY));
        assertEquals(canonicalTarget,
                RingCreate610TrackTargetingRelationship.canonicalBezierLookupKey(
                        compactAliasOwner, canonicalTarget, GEOMETRY));
        assertEquals(reconstructedTarget,
                RingCreate610TrackTargetingRelationship.presentationBezierLookupKey(
                        canonicalOwner, reconstructedTarget, GEOMETRY));
    }

    @Test
    void lowBezierLookupUsesCanonicalServerAndNearestClientKeys() {
        BlockPos canonicalOwner = new BlockPos(2_044, 120, 80);
        BlockPos reconstructedServerTarget = new BlockPos(2_052, 120, 88);
        BlockPos presentationOwner = new BlockPos(-4, 120, 80);
        BlockPos canonicalTarget = new BlockPos(4, 120, 88);

        assertEquals(canonicalTarget,
                RingCreate610TrackTargetingRelationship.canonicalBezierLookupKey(
                        canonicalOwner, reconstructedServerTarget, GEOMETRY));
        assertEquals(canonicalTarget,
                RingCreate610TrackTargetingRelationship.presentationBezierLookupKey(
                        presentationOwner, canonicalTarget, GEOMETRY));
        assertEquals(canonicalTarget,
                RingCreate610TrackTargetingRelationship.presentationBezierLookupKey(
                        presentationOwner, canonicalTarget, GEOMETRY));
    }

    private static RingCreate610TrackTargetingRelationship applyCommon(
            RingCreate610TrackTargetingRelationship value, boolean logicalClient) {
        return logicalClient ? value : value.presentationImage(2_050, GEOMETRY);
    }

    private static RingCreate610TrackTargetingRelationship applyClient(
            RingCreate610TrackTargetingRelationship value, boolean logicalClient) {
        return logicalClient ? value.presentationImage(2_050, GEOMETRY) : value;
    }
}
