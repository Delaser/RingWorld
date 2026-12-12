package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Endpoint;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.FrozenEdge;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;

/** Identity-bound winding captured while Create's native directed edge is authoritative. */
public final class RingCreate610TrackPacketEdgeCaptures {
    public record Projection(
            Object ownerToken, int ownerIdentity, List<FrozenEdge> edges) {
        public Projection {
            edges = List.copyOf(edges);
        }
    }

    public record NativeEntry(Object identity, Endpoint endpoint) {
        public NativeEntry {
            Objects.requireNonNull(identity, "identity");
            Objects.requireNonNull(endpoint, "endpoint");
        }
    }

    private record CapturedEdge(
            Endpoint endpoint,
            int winding,
            RingTrackCompatibilitySchema schema,
            Object graphToken,
            Object edgeToken,
            int graphIdentity,
            int edgeIdentity) { }

    private final IdentityHashMap<Object, CapturedEdge> captures = new IdentityHashMap<>();
    private boolean projected;

    public void capture(
            Object encodedEntry,
            Endpoint endpoint,
            int winding,
            RingTrackCompatibilitySchema schema,
            Object graphToken,
            Object edgeToken,
            int graphIdentity,
            int edgeIdentity) {
        Objects.requireNonNull(encodedEntry, "encodedEntry");
        Objects.requireNonNull(endpoint, "endpoint");
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(graphToken, "graphToken");
        Objects.requireNonNull(edgeToken, "edgeToken");
        if (projected)
            throw new IllegalStateException(
                    "Create graph packet captured an edge after queue finalization");
        CapturedEdge captured = new CapturedEdge(
                endpoint, winding, schema, graphToken, edgeToken,
                graphIdentity, edgeIdentity);
        if (captures.put(encodedEntry, captured) != null)
            throw new IllegalStateException(
                    "Create graph packet reused one encoded edge entry identity");
    }

    public Projection project(
            RingTrackCompatibilitySchema packetSchema, List<NativeEntry> finalNativeOrder) {
        Objects.requireNonNull(packetSchema, "packetSchema");
        Objects.requireNonNull(finalNativeOrder, "finalNativeOrder");
        if (projected)
            throw new IllegalStateException(
                    "Create graph packet incremental captures were projected twice");
        IdentityHashMap<Object, Boolean> consumed = new IdentityHashMap<>();
        List<FrozenEdge> frozen = new ArrayList<>(finalNativeOrder.size());
        Object graphToken = null;
        int graphIdentity = 0;
        for (NativeEntry nativeEntry : finalNativeOrder) {
            if (consumed.put(nativeEntry.identity(), Boolean.TRUE) != null)
                throw new IllegalStateException(
                        "Create graph packet consumed one encoded edge entry more than once");
            CapturedEdge captured = captures.get(nativeEntry.identity());
            if (captured == null)
                throw new IllegalStateException(
                        "Create graph packet edge lacks mutation-time winding capture: "
                                + nativeEntry.endpoint());
            if (!captured.endpoint().equals(nativeEntry.endpoint()))
                throw new IllegalStateException(
                        "Create graph packet encoded edge endpoints changed after capture");
            packetSchema.requireCompatible(captured.schema());
            if (graphToken == null) {
                graphToken = captured.graphToken();
                graphIdentity = captured.graphIdentity();
            } else if (graphToken != captured.graphToken())
                throw new IllegalStateException(
                        "Create graph packet spans multiple authoritative graph generations");
            frozen.add(new FrozenEdge(
                    captured.endpoint().fromNetId(), captured.endpoint().toNetId(),
                    captured.winding(), captured.graphToken(), captured.edgeToken(),
                    captured.graphIdentity(), captured.edgeIdentity()));
        }
        captures.clear();
        projected = true;
        return new Projection(graphToken, graphIdentity, frozen);
    }

    int retainedCaptureCount() {
        return captures.size();
    }
}
