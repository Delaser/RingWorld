package dev.ringworld.world;

import java.util.Objects;

/** Create-free canonical half-block node identity and directed edge winding math. */
public final class RingTrackCoordinates {
    private RingTrackCoordinates() {}

    public record NodeKey(int xHalf, int yHalf, int zHalf, String dimension, int yOffsetPixels)
            implements Comparable<NodeKey> {
        public NodeKey {
            Objects.requireNonNull(dimension, "dimension");
        }

        @Override
        public int compareTo(NodeKey other) {
            int compared = dimension.compareTo(other.dimension);
            if (compared != 0) return compared;
            compared = Integer.compare(yOffsetPixels, other.yOffsetPixels);
            if (compared != 0) return compared;
            compared = Integer.compare(xHalf, other.xHalf);
            if (compared != 0) return compared;
            compared = Integer.compare(yHalf, other.yHalf);
            return compared != 0 ? compared : Integer.compare(zHalf, other.zHalf);
        }
    }

    public record DirectedEdge(NodeKey from, NodeKey to, int xWindingLaps) {
        public DirectedEdge {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
        }

        public DirectedEdge reverse() {
            return new DirectedEdge(to, from, Math.negateExact(xWindingLaps));
        }

        public long localDeltaXHalf(int circumferenceHalfBlocks) {
            requireCircumference(circumferenceHalfBlocks);
            return Math.addExact((long) to.xHalf() - from.xHalf(),
                    Math.multiplyExact((long) xWindingLaps, circumferenceHalfBlocks));
        }
    }

    public static NodeKey canonical(NodeKey raw, int circumferenceHalfBlocks) {
        requireCircumference(circumferenceHalfBlocks);
        int x = Math.floorMod(raw.xHalf(), circumferenceHalfBlocks);
        return x == raw.xHalf() ? raw : new NodeKey(
                x, raw.yHalf(), raw.zHalf(), raw.dimension(), raw.yOffsetPixels());
    }

    /**
     * Derives the exact directed winding from raw saved endpoints before their
     * owner identities are canonicalized. The raw delta must be representable
     * as one canonical delta plus an integral number of laps.
     */
    public static DirectedEdge canonicalEdge(
            NodeKey rawFrom, NodeKey rawTo, int circumferenceHalfBlocks) {
        NodeKey from = canonical(rawFrom, circumferenceHalfBlocks);
        NodeKey to = canonical(rawTo, circumferenceHalfBlocks);
        long rawDelta = (long) rawTo.xHalf() - rawFrom.xHalf();
        long canonicalDelta = (long) to.xHalf() - from.xHalf();
        long residual = rawDelta - canonicalDelta;
        if (residual % circumferenceHalfBlocks != 0)
            throw new IllegalArgumentException("edge endpoints do not have integral winding");
        long winding = residual / circumferenceHalfBlocks;
        if (winding < Integer.MIN_VALUE || winding > Integer.MAX_VALUE)
            throw new IllegalArgumentException("edge winding exceeds integer range: " + winding);
        return new DirectedEdge(from, to, (int) winding);
    }

    public static long presentationXHalf(
            NodeKey from, NodeKey to, int winding, int circumferenceHalfBlocks) {
        requireCircumference(circumferenceHalfBlocks);
        return Math.addExact(to.xHalf(), Math.multiplyExact((long) winding, circumferenceHalfBlocks));
    }

    private static void requireCircumference(int circumferenceHalfBlocks) {
        if (circumferenceHalfBlocks <= 0)
            throw new IllegalArgumentException("circumference must be positive");
    }
}
