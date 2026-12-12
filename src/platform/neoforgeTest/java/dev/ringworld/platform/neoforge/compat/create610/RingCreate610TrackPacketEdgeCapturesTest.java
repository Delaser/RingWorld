package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketEdgeCaptures.NativeEntry;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Endpoint;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.List;
import org.junit.jupiter.api.Test;

class RingCreate610TrackPacketEdgeCapturesTest {
    private static final RingTrackCompatibilitySchema SCHEMA =
            new RingTrackCompatibilitySchema(1, 2_048, "6.0.10");

    @Test
    void removeAndReaddOfSameEndpointsUsesTheNewEncodedIdentity() {
        RingCreate610TrackPacketEdgeCaptures captures = captures();
        Object graphToken = new Object();
        Object removedEdgeToken = new Object();
        Object readdedEdgeToken = new Object();
        Endpoint endpoint = new Endpoint(10, 11);
        Object removedEntry = new Object();
        Object readdedEntry = new Object();
        captures.capture(removedEntry, endpoint, 1, SCHEMA,
                graphToken, removedEdgeToken, 101, 201);
        captures.capture(readdedEntry, endpoint, -1, SCHEMA,
                graphToken, readdedEdgeToken, 101, 202);

        var projection = captures.project(
                SCHEMA, List.of(new NativeEntry(readdedEntry, endpoint)));
        var frozen = projection.edges();

        assertSame(graphToken, projection.ownerToken());
        assertEquals(1, frozen.size());
        assertEquals(-1, frozen.getFirst().winding());
        assertEquals(101, frozen.getFirst().ownerIdentity());
        assertEquals(202, frozen.getFirst().edgeIdentity());
        assertSame(readdedEdgeToken, frozen.getFirst().edgeToken());
        assertEquals(0, captures.retainedCaptureCount());
    }

    @Test
    void nativeFinalOrderPrunesRemovedEntryIdentities() {
        RingCreate610TrackPacketEdgeCaptures captures = captures();
        Object retained = new Object();
        Object pruned = new Object();
        Object graphToken = new Object();
        Endpoint retainedEndpoint = new Endpoint(1, 2);
        capture(captures, retained, retainedEndpoint, 0, SCHEMA, graphToken, 100, 200);
        capture(captures, pruned, new Endpoint(2, 3), 1, SCHEMA, graphToken, 100, 201);

        var frozen = captures.project(
                SCHEMA, List.of(new NativeEntry(retained, retainedEndpoint)));

        assertEquals(List.of(retainedEndpoint), frozen.edges().stream()
                .map(edge -> new Endpoint(edge.fromNetId(), edge.toNetId())).toList());
        assertEquals(0, captures.retainedCaptureCount());
    }

    @Test
    void nativeDeleteWireShapePrunesEveryRetainedEntry() {
        RingCreate610TrackPacketEdgeCaptures captures = captures();
        Object graphToken = new Object();
        capture(captures, new Object(), new Endpoint(1, 2), 0,
                SCHEMA, graphToken, 100, 200);
        capture(captures, new Object(), new Endpoint(2, 1), 0,
                SCHEMA, graphToken, 100, 201);

        assertEquals(List.of(), captures.project(SCHEMA, List.of()).edges());
        assertEquals(0, captures.retainedCaptureCount());
    }

    @Test
    void rejectsDuplicateIdentityMissingCaptureAndEndpointDisagreement() {
        Object entry = new Object();
        Endpoint endpoint = new Endpoint(3, 4);
        Object graphToken = new Object();
        RingCreate610TrackPacketEdgeCaptures duplicate = captures();
        capture(duplicate, entry, endpoint, 1, SCHEMA, graphToken, 100, 200);
        assertThrows(IllegalStateException.class, () -> duplicate.project(
                SCHEMA, List.of(
                        new NativeEntry(entry, endpoint), new NativeEntry(entry, endpoint))));

        assertThrows(IllegalStateException.class, () -> captures().project(
                SCHEMA, List.of(new NativeEntry(new Object(), endpoint))));

        RingCreate610TrackPacketEdgeCaptures changed = captures();
        capture(changed, entry, endpoint, 1, SCHEMA, graphToken, 100, 200);
        assertThrows(IllegalStateException.class, () -> changed.project(
                SCHEMA, List.of(new NativeEntry(entry, new Endpoint(4, 3)))));
    }

    @Test
    void rejectsDuplicateCaptureAndSchemaDisagreement() {
        Object entry = new Object();
        Endpoint endpoint = new Endpoint(5, 6);
        Object graphToken = new Object();
        RingCreate610TrackPacketEdgeCaptures duplicate = captures();
        Object edgeToken = new Object();
        duplicate.capture(entry, endpoint, 0, SCHEMA,
                graphToken, edgeToken, 100, 200);
        assertThrows(IllegalStateException.class,
                () -> duplicate.capture(entry, endpoint, 0,
                        SCHEMA, graphToken, edgeToken, 100, 200));

        RingCreate610TrackPacketEdgeCaptures staleSchema = captures();
        staleSchema.capture(entry, endpoint, 0,
                new RingTrackCompatibilitySchema(1, 4_096, "6.0.10"),
                graphToken, new Object(), 100, 200);
        assertThrows(IllegalArgumentException.class, () -> staleSchema.project(
                SCHEMA, List.of(new NativeEntry(entry, endpoint))));
    }

    @Test
    void successfulProjectionDiscardsMutableStateAndRejectsLaterMutation() {
        RingCreate610TrackPacketEdgeCaptures captures = captures();
        Object entry = new Object();
        Object graphToken = new Object();
        Endpoint endpoint = new Endpoint(7, 8);
        capture(captures, entry, endpoint, 1, SCHEMA, graphToken, 100, 200);
        captures.project(SCHEMA, List.of(new NativeEntry(entry, endpoint)));

        assertEquals(0, captures.retainedCaptureCount());
        assertThrows(IllegalStateException.class,
                () -> captures.capture(new Object(), endpoint, 1,
                        SCHEMA, graphToken, new Object(), 100, 201));
        assertThrows(IllegalStateException.class,
                () -> captures.project(SCHEMA, List.of(new NativeEntry(entry, endpoint))));
    }

    @Test
    void packetGenerationsAtoBtoARemainIdentityIsolated() {
        Object aFirst = new Object();
        Object b = new Object();
        Object aSecond = new Object();
        Object firstAToken = new Object();
        Object bToken = new Object();
        Object secondAToken = new Object();
        Endpoint sameEndpoint = new Endpoint(20, 21);
        RingCreate610TrackPacketEdgeCaptures firstA = captures();
        RingCreate610TrackPacketEdgeCaptures packetB = captures();
        RingCreate610TrackPacketEdgeCaptures secondA = captures();
        capture(firstA, aFirst, sameEndpoint, 1, SCHEMA, firstAToken, 301, 401);
        capture(packetB, b, sameEndpoint, 0, SCHEMA, bToken, 302, 402);
        capture(secondA, aSecond, sameEndpoint, -1, SCHEMA, secondAToken, 303, 403);

        assertEquals(1, firstA.project(
                SCHEMA, List.of(new NativeEntry(aFirst, sameEndpoint)))
                .edges().getFirst().winding());
        assertEquals(0, packetB.project(
                SCHEMA, List.of(new NativeEntry(b, sameEndpoint)))
                .edges().getFirst().winding());
        assertEquals(-1, secondA.project(
                SCHEMA, List.of(new NativeEntry(aSecond, sameEndpoint)))
                .edges().getFirst().winding());
    }

    @Test
    void onePacketCannotMixAuthoritativeGraphGenerations() {
        RingCreate610TrackPacketEdgeCaptures captures = captures();
        Object first = new Object();
        Object replacement = new Object();
        Object firstGraphToken = new Object();
        Object replacementGraphToken = new Object();
        Endpoint firstEndpoint = new Endpoint(30, 31);
        Endpoint replacementEndpoint = new Endpoint(31, 32);
        capture(captures, first, firstEndpoint, 0,
                SCHEMA, firstGraphToken, 501, 601);
        capture(captures, replacement, replacementEndpoint, 0,
                SCHEMA, replacementGraphToken, 501, 602);

        assertThrows(IllegalStateException.class, () -> captures.project(SCHEMA, List.of(
                new NativeEntry(first, firstEndpoint),
                new NativeEntry(replacement, replacementEndpoint))));
    }

    private static RingCreate610TrackPacketEdgeCaptures captures() {
        return new RingCreate610TrackPacketEdgeCaptures();
    }

    private static void capture(
            RingCreate610TrackPacketEdgeCaptures captures,
            Object encodedEntry,
            Endpoint endpoint,
            int winding,
            RingTrackCompatibilitySchema schema,
            Object graphToken,
            int graphIdentity,
            int edgeIdentity) {
        captures.capture(encodedEntry, endpoint, winding, schema,
                graphToken, new Object(), graphIdentity, edgeIdentity);
    }
}
