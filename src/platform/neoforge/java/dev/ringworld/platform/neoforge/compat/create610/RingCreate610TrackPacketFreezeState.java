package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable server-finalized ownership carried by one exact Create graph packet. */
public final class RingCreate610TrackPacketFreezeState {
    public record Endpoint(int fromNetId, int toNetId) { }

    public record ResolvedWinding(
            int winding, int reciprocalWinding, Object ownerToken, Object edgeToken,
            int ownerIdentity, int edgeIdentity) {
        public ResolvedWinding {
            Objects.requireNonNull(ownerToken, "ownerToken");
            Objects.requireNonNull(edgeToken, "edgeToken");
        }

        public ResolvedWinding(
                int winding, int reciprocalWinding, Object ownerToken, int ownerIdentity) {
            this(winding, reciprocalWinding, ownerToken, ownerToken, ownerIdentity, 0);
        }
    }

    @FunctionalInterface
    public interface Resolver {
        ResolvedWinding resolve(Endpoint endpoint);
    }

    public record FrozenEdge(
            int fromNetId, int toNetId, int winding, Object ownerToken, Object edgeToken,
            int ownerIdentity, int edgeIdentity) {
        public FrozenEdge {
            Objects.requireNonNull(ownerToken, "ownerToken");
            Objects.requireNonNull(edgeToken, "edgeToken");
        }

        public FrozenEdge(
                int fromNetId, int toNetId, int winding,
                Object ownerToken, int ownerIdentity) {
            this(fromNetId, toNetId, winding,
                    ownerToken, ownerToken, ownerIdentity, 0);
        }
    }

    public record Snapshot(
            int packetIdentity,
            UUID graphId,
            int graphNetId,
            Object ownerToken,
            int ownerIdentity,
            boolean fullWipe,
            boolean deletesGraph,
            RingTrackCompatibilitySchema schema,
            List<FrozenEdge> edges) {
        public Snapshot {
            Objects.requireNonNull(graphId, "graphId");
            Objects.requireNonNull(ownerToken, "ownerToken");
            Objects.requireNonNull(schema, "schema");
            edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
        }
    }

    private RingCreate610TrackPacketFreezeState() { }

    public static Snapshot capture(
            int packetIdentity,
            UUID graphId,
            int graphNetId,
            Object ownerToken,
            int ownerIdentity,
            boolean fullWipe,
            boolean deletesGraph,
            RingTrackCompatibilitySchema schema,
            List<Endpoint> nativeOrder,
            Resolver resolver) {
        Objects.requireNonNull(nativeOrder, "nativeOrder");
        Objects.requireNonNull(resolver, "resolver");
        List<FrozenEdge> frozen = new ArrayList<>(nativeOrder.size());
        for (Endpoint endpoint : nativeOrder) {
            ResolvedWinding resolved = Objects.requireNonNull(
                    resolver.resolve(endpoint), "resolved winding");
            int opposite;
            try {
                opposite = Math.negateExact(resolved.winding());
            } catch (ArithmeticException overflow) {
                throw new IllegalStateException(
                        "Create directed-edge winding cannot be reversed exactly", overflow);
            }
            if (resolved.reciprocalWinding() != opposite) {
                throw new IllegalStateException(
                        "Create reciprocal directed-edge winding mismatch for "
                                + endpoint.fromNetId() + "->" + endpoint.toNetId());
            }
            frozen.add(new FrozenEdge(
                    endpoint.fromNetId(), endpoint.toNetId(), resolved.winding(),
                    resolved.ownerToken(), resolved.edgeToken(),
                    resolved.ownerIdentity(), resolved.edgeIdentity()));
        }
        return new Snapshot(packetIdentity, graphId, graphNetId, ownerToken, ownerIdentity,
                fullWipe, deletesGraph, schema, frozen);
    }

    public static Snapshot freeze(Snapshot existing, Snapshot candidate) {
        Objects.requireNonNull(candidate, "candidate");
        if (existing == null) return candidate;
        if (!ringworld$sameExactGeneration(existing, candidate)) {
            throw new IllegalStateException(
                    "Create graph packet ownership changed after winding freeze");
        }
        return existing;
    }

    private static boolean ringworld$sameExactGeneration(
            Snapshot existing, Snapshot candidate) {
        if (existing.packetIdentity() != candidate.packetIdentity()
                || !existing.graphId().equals(candidate.graphId())
                || existing.graphNetId() != candidate.graphNetId()
                || existing.ownerToken() != candidate.ownerToken()
                || existing.fullWipe() != candidate.fullWipe()
                || existing.deletesGraph() != candidate.deletesGraph()
                || !existing.schema().equals(candidate.schema())
                || existing.edges().size() != candidate.edges().size()) return false;
        for (int index = 0; index < existing.edges().size(); index++) {
            FrozenEdge left = existing.edges().get(index);
            FrozenEdge right = candidate.edges().get(index);
            if (left.fromNetId() != right.fromNetId()
                    || left.toNetId() != right.toNetId()
                    || left.winding() != right.winding()
                    || left.ownerToken() != right.ownerToken()
                    || left.edgeToken() != right.edgeToken()) return false;
        }
        return true;
    }

    public static void validatePacketShape(
            Snapshot snapshot,
            int currentPacketIdentity,
            UUID currentGraphId,
            int currentGraphNetId,
            boolean currentFullWipe,
            boolean currentDeletesGraph,
            List<Endpoint> currentNativeOrder) {
        if (snapshot == null)
            throw new IllegalStateException("Create graph packet was not finalized before encode");
        if (snapshot.packetIdentity() != currentPacketIdentity) {
            throw new IllegalStateException(
                    "Create graph packet freeze belongs to a different packet identity");
        }
        if (!snapshot.graphId().equals(currentGraphId)
                || snapshot.graphNetId() != currentGraphNetId
                || snapshot.fullWipe() != currentFullWipe
                || snapshot.deletesGraph() != currentDeletesGraph) {
            throw new IllegalStateException(
                    "Create graph packet header changed after winding freeze");
        }
        Objects.requireNonNull(currentNativeOrder, "currentNativeOrder");
        if (snapshot.edges().size() != currentNativeOrder.size()) {
            throw new IllegalStateException(
                    "Create graph packet mutated after winding freeze: frozen="
                            + snapshot.edges().size() + ", native=" + currentNativeOrder.size());
        }
        for (int index = 0; index < currentNativeOrder.size(); index++) {
            Endpoint endpoint = currentNativeOrder.get(index);
            FrozenEdge edge = snapshot.edges().get(index);
            if (endpoint.fromNetId() != edge.fromNetId()
                    || endpoint.toNetId() != edge.toNetId()) {
                throw new IllegalStateException(
                        "Create graph packet endpoint order changed after winding freeze at "
                                + index);
            }
        }
    }
}
