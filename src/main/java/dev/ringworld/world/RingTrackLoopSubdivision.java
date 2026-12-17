package dev.ringworld.world;

import dev.ringworld.world.RingTrackCoordinates.NodeKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Pure selection model for deterministic full-loop subdivision using real discovered track nodes. */
public final class RingTrackLoopSubdivision {
    private RingTrackLoopSubdivision() {}

    /** A node actually discovered on the track, paired with monotonic distance from the loop start. */
    public record PhysicalNode(NodeKey node, long distanceHalfBlocks) {
        public PhysicalNode { Objects.requireNonNull(node, "node"); }
    }

    /**
     * Selects the start and the nearest real node to the one-third and two-third
     * circumference landmarks. It never manufactures a node or alias. Ties use
     * canonical node order, making rebuilds stable for an unchanged track.
     */
    public static List<PhysicalNode> selectThree(
            List<PhysicalNode> discovered, int circumferenceHalfBlocks) {
        if (circumferenceHalfBlocks <= 2)
            throw new IllegalArgumentException("circumference is too small to subdivide");
        List<PhysicalNode> candidates = List.copyOf(discovered);
        if (candidates.size() < 3) throw new IllegalArgumentException(
                "full loop has fewer than three real discovered nodes");
        for (PhysicalNode candidate : candidates) {
            if (candidate.distanceHalfBlocks() < 0
                    || candidate.distanceHalfBlocks() >= circumferenceHalfBlocks)
                throw new IllegalArgumentException("discovered node is outside one loop");
        }
        PhysicalNode start = candidates.stream().min(Comparator
                .comparingLong(PhysicalNode::distanceHalfBlocks)
                .thenComparing(PhysicalNode::node)).orElseThrow();
        PhysicalNode oneThird = nearest(candidates, circumferenceHalfBlocks / 3.0);
        PhysicalNode twoThirds = nearest(candidates, circumferenceHalfBlocks * 2.0 / 3.0);
        List<PhysicalNode> selected = new ArrayList<>(List.of(start, oneThird, twoThirds));
        selected.sort(Comparator.comparingLong(PhysicalNode::distanceHalfBlocks)
                .thenComparing(PhysicalNode::node));
        if (selected.stream().map(PhysicalNode::node).distinct().count() != 3)
            throw new IllegalArgumentException("real nodes do not support stable three-way subdivision");
        return List.copyOf(selected);
    }

    private static PhysicalNode nearest(List<PhysicalNode> candidates, double target) {
        return candidates.stream().min(Comparator
                .comparingDouble((PhysicalNode candidate) ->
                        Math.abs(candidate.distanceHalfBlocks() - target))
                .thenComparing(PhysicalNode::node)).orElseThrow();
    }
}
