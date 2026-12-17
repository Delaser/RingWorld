package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Endpoint;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.ResolvedWinding;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Snapshot;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RingCreate610TrackPacketFreezeStateTest {
    private static final UUID GRAPH = UUID.fromString("b490dc17-1ab2-4bdf-a68a-e164bda43a95");
    private static final RingTrackCompatibilitySchema SCHEMA =
            new RingTrackCompatibilitySchema(1, 2_048, "6.0.10");
    private static final Object OWNER_TOKEN = new Object();
    private static final Object EDGE_TOKEN = new Object();

    @Test
    void freezesPacketAndOwnerIdentityWithOppositeAuthoritativeWinding() {
        Snapshot snapshot = capture(101, 202, List.of(new Endpoint(3, 4)),
                endpoint -> new ResolvedWinding(1, -1, OWNER_TOKEN, 202));
        assertEquals(101, snapshot.packetIdentity());
        assertEquals(202, snapshot.ownerIdentity());
        assertEquals(1, snapshot.edges().getFirst().winding());
        validate(snapshot, 101, List.of(new Endpoint(3, 4)));
        assertSame(snapshot, RingCreate610TrackPacketFreezeState.freeze(snapshot, snapshot));
    }

    @Test
    void rejectsOwnerPacketSchemaAndContentChangesOnRefreeze() {
        Snapshot original = capture(101, 202, List.of(new Endpoint(3, 4)),
                endpoint -> new ResolvedWinding(1, -1, OWNER_TOKEN, 202));
        assertThrows(IllegalStateException.class, () -> RingCreate610TrackPacketFreezeState.freeze(
                original, capture(102, 202, List.of(new Endpoint(3, 4)),
                        endpoint -> new ResolvedWinding(1, -1, OWNER_TOKEN, 202))));
        Snapshot changedSchema = RingCreate610TrackPacketFreezeState.capture(
                101, GRAPH, 7, OWNER_TOKEN, 202, false, false,
                new RingTrackCompatibilitySchema(1, 4_096, "6.0.10"),
                List.of(new Endpoint(3, 4)),
                endpoint -> new ResolvedWinding(1, -1, OWNER_TOKEN, 202));
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackPacketFreezeState.freeze(original, changedSchema));
        assertThrows(IllegalStateException.class, () -> RingCreate610TrackPacketFreezeState.freeze(
                original, capture(101, 202, List.of(new Endpoint(3, 4)),
                        endpoint -> new ResolvedWinding(0, 0, OWNER_TOKEN, 202))));
    }

    @Test
    void exactEdgeTokenRejectsSameGraphReplacementDespiteCollidingDiagnostics() {
        Object firstEdgeToken = new Object();
        Object replacementEdgeToken = new Object();
        int collidingOwnerIdentity = 808;
        int collidingEdgeIdentity = 909;
        Snapshot original = capture(105, OWNER_TOKEN, collidingOwnerIdentity,
                List.of(new Endpoint(3, 4)), endpoint -> new ResolvedWinding(
                        1, -1, OWNER_TOKEN, firstEdgeToken,
                        collidingOwnerIdentity, collidingEdgeIdentity));
        Snapshot replacement = capture(105, OWNER_TOKEN, collidingOwnerIdentity,
                List.of(new Endpoint(3, 4)), endpoint -> new ResolvedWinding(
                        1, -1, OWNER_TOKEN, replacementEdgeToken,
                        collidingOwnerIdentity, collidingEdgeIdentity));

        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackPacketFreezeState.freeze(original, replacement));
    }

    @Test
    void diagnosticIdentityChangesAloneDoNotDecideExactGenerationEquality() {
        Snapshot original = capture(106, OWNER_TOKEN, 1001,
                List.of(new Endpoint(3, 4)), endpoint -> new ResolvedWinding(
                        1, -1, OWNER_TOKEN, EDGE_TOKEN, 1001, 2001));
        Snapshot changedDiagnostics = capture(106, OWNER_TOKEN, 1002,
                List.of(new Endpoint(3, 4)), endpoint -> new ResolvedWinding(
                        1, -1, OWNER_TOKEN, EDGE_TOKEN, 1002, 2002));

        assertSame(original, RingCreate610TrackPacketFreezeState.freeze(
                original, changedDiagnostics));
    }

    @Test
    void rejectsNativeMutationWrongPacketAndInvalidReciprocal() {
        Snapshot snapshot = capture(101, 202,
                List.of(new Endpoint(3, 4), new Endpoint(4, 3)),
                endpoint -> endpoint.fromNetId() == 3
                        ? new ResolvedWinding(1, -1, OWNER_TOKEN, 202)
                        : new ResolvedWinding(-1, 1, OWNER_TOKEN, 202));
        assertThrows(IllegalStateException.class,
                () -> validate(snapshot, 102,
                        List.of(new Endpoint(3, 4), new Endpoint(4, 3))));
        assertThrows(IllegalStateException.class,
                () -> validate(snapshot, 101,
                        List.of(new Endpoint(4, 3), new Endpoint(3, 4))));
        assertThrows(IllegalStateException.class,
                () -> validate(snapshot, 101, List.of(new Endpoint(3, 4))));
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackPacketFreezeState.validatePacketShape(
                        snapshot, 101, GRAPH, 7, true, false,
                        List.of(new Endpoint(3, 4), new Endpoint(4, 3))));
        assertThrows(IllegalStateException.class,
                () -> capture(101, 202, List.of(new Endpoint(3, 4)),
                        endpoint -> new ResolvedWinding(1, 1, OWNER_TOKEN, 202)));
        assertThrows(IllegalStateException.class,
                () -> capture(101, 202, List.of(new Endpoint(3, 4)),
                        endpoint -> new ResolvedWinding(
                                Integer.MIN_VALUE, 0, OWNER_TOKEN, 202)));
    }

    @Test
    void reciprocalPairMayStraddleNativeThousandEntryChunks() {
        List<Endpoint> firstChunk = new ArrayList<>();
        for (int index = 0; index < 999; index++)
            firstChunk.add(new Endpoint(index * 2, index * 2 + 1));
        Endpoint forward = new Endpoint(50_000, 50_001);
        Endpoint reverse = new Endpoint(50_001, 50_000);
        firstChunk.add(forward);
        List<Endpoint> secondChunk = new ArrayList<>();
        secondChunk.add(reverse);
        for (int index = 0; index < 1_047; index++)
            secondChunk.add(new Endpoint(60_000 + index * 2, 60_001 + index * 2));

        Map<Endpoint, ResolvedWinding> seamPair = Map.of(
                forward, new ResolvedWinding(1, -1, OWNER_TOKEN, 202),
                reverse, new ResolvedWinding(-1, 1, OWNER_TOKEN, 202));
        var resolver = (RingCreate610TrackPacketFreezeState.Resolver) endpoint ->
                seamPair.getOrDefault(endpoint,
                        new ResolvedWinding(0, 0, OWNER_TOKEN, 202));
        Snapshot first = RingCreate610TrackPacketFreezeState.capture(
                101, GRAPH, 7, OWNER_TOKEN, 202,
                false, false, SCHEMA, firstChunk, resolver);
        Snapshot second = RingCreate610TrackPacketFreezeState.capture(
                102, GRAPH, 7, OWNER_TOKEN, 202,
                false, false, SCHEMA, secondChunk, resolver);

        assertEquals(1_000, first.edges().size());
        assertEquals(1_048, second.edges().size());
        assertEquals(1, first.edges().getLast().winding());
        assertEquals(-1, second.edges().getFirst().winding());
    }

    @Test
    void deleteAndFullWipeCanFreezeAnExplicitEmptySnapshot() {
        Snapshot empty = capture(303, 0, List.of(), endpoint -> {
            throw new AssertionError("empty packet attempted edge resolution");
        });
        assertEquals(List.of(), empty.edges());
        validate(empty, 303, List.of());
    }

    @Test
    void queuedPacketsRetainTheirOwnAtoBtoANativeGenerations() {
        UUID graphB = UUID.fromString("747c9a5a-b52f-4295-9877-339f041dbbcd");
        Endpoint aFirstEdge = new Endpoint(10, 11);
        Endpoint bEdge = new Endpoint(20, 21);
        Endpoint aReplacementEdge = new Endpoint(30, 31);
        Snapshot queuedAFirst = RingCreate610TrackPacketFreezeState.capture(
                401, GRAPH, 7, OWNER_TOKEN, 501,
                false, false, SCHEMA, List.of(aFirstEdge),
                endpoint -> new ResolvedWinding(1, -1, OWNER_TOKEN, 501));
        Snapshot queuedB = RingCreate610TrackPacketFreezeState.capture(
                402, graphB, 8, OWNER_TOKEN, 502,
                false, false, SCHEMA, List.of(bEdge),
                endpoint -> new ResolvedWinding(0, 0, OWNER_TOKEN, 502));
        Snapshot queuedAReplacement = RingCreate610TrackPacketFreezeState.capture(
                403, GRAPH, 7, OWNER_TOKEN, 503, false, false, SCHEMA,
                List.of(aReplacementEdge),
                endpoint -> new ResolvedWinding(-1, 1, OWNER_TOKEN, 503));

        RingCreate610TrackPacketFreezeState.validatePacketShape(
                queuedAFirst, 401, GRAPH, 7, false, false, List.of(aFirstEdge));
        RingCreate610TrackPacketFreezeState.validatePacketShape(
                queuedB, 402, graphB, 8, false, false, List.of(bEdge));
        RingCreate610TrackPacketFreezeState.validatePacketShape(
                queuedAReplacement, 403, GRAPH, 7, false, false,
                List.of(aReplacementEdge));
        assertEquals(501, queuedAFirst.ownerIdentity());
        assertEquals(503, queuedAReplacement.ownerIdentity());
        assertEquals(10, queuedAFirst.edges().getFirst().fromNetId());
        assertEquals(30, queuedAReplacement.edges().getFirst().fromNetId());
    }

    @Test
    void queuedGenerationRemainsValidAfterLiveOwnerReplacement() {
        Endpoint edge = new Endpoint(143, 144);
        Object queuedToken = new Object();
        Object replacementToken = new Object();
        Snapshot queued = capture(501, queuedToken, 601, List.of(edge),
                endpoint -> new ResolvedWinding(1, -1, queuedToken, 601));

        int collidingDiagnosticIdentity = 601;
        validate(queued, 501, List.of(edge));
        assertEquals(601, queued.ownerIdentity());
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackPacketFreezeState.freeze(
                        queued, capture(501, replacementToken,
                                collidingDiagnosticIdentity, List.of(edge),
                                endpoint -> new ResolvedWinding(1, -1,
                                        replacementToken, collidingDiagnosticIdentity))));
    }

    private static Snapshot capture(
            int packetIdentity,
            int ownerIdentity,
            List<Endpoint> nativeOrder,
            RingCreate610TrackPacketFreezeState.Resolver resolver) {
        return capture(packetIdentity, OWNER_TOKEN, ownerIdentity, nativeOrder, resolver);
    }

    private static Snapshot capture(
            int packetIdentity,
            Object ownerToken,
            int ownerIdentity,
            List<Endpoint> nativeOrder,
            RingCreate610TrackPacketFreezeState.Resolver resolver) {
        return RingCreate610TrackPacketFreezeState.capture(
                packetIdentity, GRAPH, 7, ownerToken, ownerIdentity, false, false,
                SCHEMA, nativeOrder, resolver);
    }

    private static void validate(
            Snapshot snapshot, int packetIdentity, List<Endpoint> nativeOrder) {
        RingCreate610TrackPacketFreezeState.validatePacketShape(
                snapshot, packetIdentity, GRAPH, 7, false, false, nativeOrder);
    }
}
