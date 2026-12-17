package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingTrackCoordinates.DirectedEdge;
import dev.ringworld.world.RingTrackCoordinates.NodeKey;
import org.junit.jupiter.api.Test;

class RingTrackCoordinatesTest {
    private static final int PERIOD = 4_096;

    @Test
    void canonicalizesHalfBlockAliasesWithoutChangingOtherIdentityFields() {
        NodeKey canonical = new NodeKey(0, 240, 265, "minecraft:overworld", 3);
        assertSame(canonical, RingTrackCoordinates.canonical(canonical, PERIOD));
        assertEquals(canonical, RingTrackCoordinates.canonical(
                new NodeKey(4_096, 240, 265, "minecraft:overworld", 3), PERIOD));
        assertEquals(new NodeKey(4_088, 240, 265, "minecraft:overworld", 3),
                RingTrackCoordinates.canonical(
                        new NodeKey(-8, 240, 265, "minecraft:overworld", 3), PERIOD));
    }

    @Test
    void derivesOppositeWindingsInBothSeamDirections() {
        DirectedEdge positive = RingTrackCoordinates.canonicalEdge(
                node(4_088), node(4_106), PERIOD);
        DirectedEdge negative = RingTrackCoordinates.canonicalEdge(
                node(10), node(-8), PERIOD);

        assertEquals(1, positive.xWindingLaps());
        assertEquals(18, positive.localDeltaXHalf(PERIOD));
        assertEquals(-1, negative.xWindingLaps());
        assertEquals(-18, negative.localDeltaXHalf(PERIOD));
        assertEquals(positive.reverse(), RingTrackCoordinates.canonicalEdge(
                node(4_106), node(4_088), PERIOD));
    }

    @Test
    void preservesAlreadyLocalAndMultiLapIntent() {
        assertEquals(0, RingTrackCoordinates.canonicalEdge(node(100), node(120), PERIOD).xWindingLaps());
        DirectedEdge multiLap = RingTrackCoordinates.canonicalEdge(
                node(-8 - 3 * PERIOD), node(10 + 2 * PERIOD), PERIOD);
        assertEquals(6, multiLap.xWindingLaps());
        assertEquals(18L + 5L * PERIOD, multiLap.localDeltaXHalf(PERIOD));
    }

    @Test
    void exactHalfCircumferenceRetainsSavedDirectionInsteadOfApplyingANearestTie() {
        DirectedEdge positive = RingTrackCoordinates.canonicalEdge(node(0), node(PERIOD / 2), PERIOD);
        DirectedEdge negative = RingTrackCoordinates.canonicalEdge(node(PERIOD), node(PERIOD / 2), PERIOD);
        assertEquals(PERIOD / 2, positive.localDeltaXHalf(PERIOD));
        assertEquals(-PERIOD / 2, negative.localDeltaXHalf(PERIOD));
    }

    @Test
    void rejectsInvalidPeriodsAndOverflow() {
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackCoordinates.canonical(node(0), 0));
        DirectedEdge edge = new DirectedEdge(node(0), node(1), Integer.MIN_VALUE);
        assertThrows(ArithmeticException.class,
                edge::reverse);
    }

    @Test
    void schemaRequiresExactTupleAndPeerEquality() {
        RingTrackCompatibilitySchema schema = new RingTrackCompatibilitySchema(1, 2_048, "6.0.10");
        assertEquals(PERIOD, schema.circumferenceHalfBlocks());
        schema.requireCompatible(new RingTrackCompatibilitySchema(1, 2_048, "6.0.10"));
        assertThrows(IllegalArgumentException.class,
                () -> schema.requireCompatible(new RingTrackCompatibilitySchema(1, 4_096, "6.0.10")));
        assertThrows(IllegalArgumentException.class,
                () -> new RingTrackCompatibilitySchema(2, 2_048, "6.0.10"));
        assertThrows(IllegalArgumentException.class,
                () -> new RingTrackCompatibilitySchema(1, 2_048, "6.0.11"));
    }

    private static NodeKey node(int x) {
        return new NodeKey(x, 240, 265, "minecraft:overworld", 0);
    }
}
