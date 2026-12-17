package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingTrackCoordinates.NodeKey;
import dev.ringworld.world.RingTrackLoopSubdivision.PhysicalNode;
import java.util.List;
import org.junit.jupiter.api.Test;

class RingTrackLoopSubdivisionTest {
    @Test
    void selectsOnlyStableRealNodesAtThreeLoopLandmarks() {
        PhysicalNode start = physical(0, 0);
        PhysicalNode oneThird = physical(1_366, 1_366);
        PhysicalNode twoThirds = physical(2_731, 2_731);
        List<PhysicalNode> discovered = List.of(
                physical(3_700, 3_700), twoThirds, physical(2_000, 2_000),
                start, physical(500, 500), oneThird);

        assertEquals(List.of(start, oneThird, twoThirds),
                RingTrackLoopSubdivision.selectThree(discovered, 4_096));
        assertEquals(List.of(start, oneThird, twoThirds),
                RingTrackLoopSubdivision.selectThree(List.copyOf(discovered), 4_096));
    }

    @Test
    void landmarkTieUsesCanonicalNodeOrder() {
        PhysicalNode low = physical(1_365, 1_365);
        PhysicalNode high = physical(1_367, 1_367);
        List<PhysicalNode> selected = RingTrackLoopSubdivision.selectThree(
                List.of(physical(0, 0), high, low, physical(2_732, 2_732)), 4_098);
        assertEquals(low, selected.get(1));
    }

    @Test
    void threeRealNodesRepresentOneCompleteWindingWithoutASelfEdge() {
        List<PhysicalNode> selected = RingTrackLoopSubdivision.selectThree(List.of(
                physical(0, 0), physical(1_366, 1_366), physical(2_731, 2_731),
                physical(3_900, 3_900)), 4_096);
        long first = RingTrackCoordinates.canonicalEdge(
                selected.get(0).node(), selected.get(1).node(), 4_096).localDeltaXHalf(4_096);
        long second = RingTrackCoordinates.canonicalEdge(
                selected.get(1).node(), selected.get(2).node(), 4_096).localDeltaXHalf(4_096);
        RingTrackCoordinates.NodeKey closingImage = new RingTrackCoordinates.NodeKey(
                4_096, selected.get(0).node().yHalf(), selected.get(0).node().zHalf(),
                selected.get(0).node().dimension(), selected.get(0).node().yOffsetPixels());
        long third = RingTrackCoordinates.canonicalEdge(
                selected.get(2).node(), closingImage, 4_096).localDeltaXHalf(4_096);
        assertEquals(4_096, first + second + third);
    }

    @Test
    void failsClosedWhenTrackPropagatorDoesNotDiscoverThreeLegitimateNodes() {
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackLoopSubdivision.selectThree(
                        List.of(physical(0, 0), physical(2_000, 2_000)), 4_096));
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackLoopSubdivision.selectThree(List.of(
                        physical(0, 0), physical(1, 0), physical(2, 2_731)), 4_096));
    }

    private static PhysicalNode physical(int x, long distance) {
        return new PhysicalNode(new NodeKey(x, 120, 17, "minecraft:overworld", 0), distance);
    }
}
