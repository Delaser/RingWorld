package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ringworld.world.RingTrackMigration.Analysis;
import dev.ringworld.world.RingTrackMigration.Outcome;
import dev.ringworld.world.RingTrackNbt.ByteValue;
import dev.ringworld.world.RingTrackNbt.CompoundValue;
import dev.ringworld.world.RingTrackNbt.DoubleValue;
import dev.ringworld.world.RingTrackNbt.IntArrayValue;
import dev.ringworld.world.RingTrackNbt.IntValue;
import dev.ringworld.world.RingTrackNbt.ListValue;
import dev.ringworld.world.RingTrackNbt.StringValue;
import dev.ringworld.world.RingTrackNbt.Value;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class RingTrackMigrationTest {
    private static final RingTrackCompatibilitySchema SCHEMA =
            new RingTrackCompatibilitySchema(1, 2_048, "6.0.8");
    private static final int[] GRAPH_A = {0, 0, 0, 2};
    private static final int[] GRAPH_B = {0, 0, 0, 1};

    @Test
    void normalGraphOnlyGainsSchemaAndZeroWindingThenBecomesByteStable() throws IOException {
        CompoundValue source = normalGraph();
        Analysis first = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(Outcome.MIGRATABLE, first.outcome());
        assertFalse(first.changesOwnership());
        assertEquals(new RingTrackMigration.Summary(1, 2, 2, 1, 2, 2, 0, 0), first.summary());

        Analysis second = RingTrackMigration.analyze(first.candidate(), SCHEMA);
        assertEquals(Outcome.READY, second.outcome());
        assertSame(second.source(), second.candidate());
        assertArrayEquals(RingTrackNbt.write(first.candidate()), RingTrackNbt.write(second.candidate()));
    }

    @Test
    void existingSchemaMustBeExactBeforeAnyWindingIsTrusted() {
        CompoundValue exact = migrated(normalGraph());
        CompoundValue marker = compound(exact.get(RingTrackCompatibilityFields.ROOT_SCHEMA));
        List<CompoundValue> invalid = List.of(
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                        marker.with(RingTrackCompatibilityFields.SCHEMA, new IntValue(2))),
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                        marker.with(RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                                new IntValue(4_096))),
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                        marker.with(RingTrackCompatibilityFields.CREATE_VERSION,
                                new StringValue("6.0.9"))),
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                        marker.without(RingTrackCompatibilityFields.CREATE_VERSION)),
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                        marker.with(RingTrackCompatibilityFields.SCHEMA,
                                new StringValue("1"))),
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                        marker.with("FutureField", new IntValue(1))),
                exact.with(RingTrackCompatibilityFields.ROOT_SCHEMA, new IntValue(1)));

        for (int index = 0; index < invalid.size(); index++) {
            String expected = index < 3 ? "schema-mismatch" : "malformed-schema";
            assertConflict(invalid.get(index), expected);
        }
    }

    @Test
    void windingProvenanceIsAllOrNothingAndValidatedBeforeUse() {
        CompoundValue foreign = transformFirstEdgeData(normalGraph(),
                edge -> edge.with(RingTrackCompatibilityFields.EDGE_X_WINDING,
                        new IntValue(0)));
        assertConflict(foreign, "foreign-winding");
        assertConflict(normalGraph().with("Unknown", compoundOf(
                RingTrackCompatibilityFields.EDGE_X_WINDING, new IntValue(0))),
                "foreign-winding");

        CompoundValue exact = migrated(normalGraph());
        assertConflict(transformFirstEdgeData(exact,
                edge -> edge.without(RingTrackCompatibilityFields.EDGE_X_WINDING)),
                "missing-winding");
        assertConflict(transformFirstEdgeData(exact,
                edge -> edge.with(RingTrackCompatibilityFields.EDGE_X_WINDING,
                        new StringValue("zero"))), "malformed-winding");
        assertConflict(transformFirstEdgeData(exact,
                edge -> edge.with(RingTrackCompatibilityFields.EDGE_X_WINDING,
                        new IntValue(Integer.MIN_VALUE))), "invalid-winding-range");
        assertConflict(transformFirstEdgeData(exact,
                edge -> edge.with(RingTrackCompatibilityFields.EDGE_X_WINDING,
                        new IntValue(1))), "missing-reverse-edge");
    }

    @Test
    void exactSchemaRejectsAStaleNoncanonicalOwner() {
        CompoundValue exact = migrated(normalGraph());
        CompoundValue graph = compound(list(exact, "RailGraphs").values().get(0));
        List<Value> nodes = new ArrayList<>(list(graph, "Nodes").values());
        CompoundValue node = compound(nodes.get(0));
        CompoundValue location = compound(node.get("Location"));
        int x = ((IntValue) location.get("X")).value();
        nodes.set(0, node.with("Location", location.with("X", new IntValue(x + SCHEMA.circumferenceHalfBlocks()))));
        CompoundValue stale = exact.with("RailGraphs", listOf((byte) 10,
                graph.with("Nodes", new ListValue((byte) 10, nodes))));
        assertConflict(stale, "noncanonical-schema-owner");
    }

    @Test
    void exactSchemaRejectsCrossGraphOwnerAliasesInsteadOfMergingThem() {
        CompoundValue exact = migrated(normalGraph());
        List<Value> graphs = new ArrayList<>(list(exact, "RailGraphs").values());
        graphs.add(compound(graphs.get(0)).with(
                "Id", new IntArrayValue(new int[] {7, 6, 5, 4})));
        CompoundValue duplicated = exact.with(
                "RailGraphs", new ListValue((byte) 10, graphs));
        assertConflict(duplicated, "duplicate-canonical-owner");
    }

    @Test
    void exactDimensionPaletteAndOwnerIndicesAreUnambiguous() {
        CompoundValue exact = migrated(normalGraph());
        List<Value> dimensions = new ArrayList<>(list(exact, "DimensionPalette").values());
        dimensions.add(dimensions.get(0));
        assertConflict(exact.with("DimensionPalette", new ListValue((byte) 10, dimensions)),
                "duplicate-dimension-palette-entry");

        CompoundValue graph = compound(list(exact, "RailGraphs").values().get(0));
        List<Value> nodes = new ArrayList<>(list(graph, "Nodes").values());
        CompoundValue node = compound(nodes.get(0));
        nodes.set(0, node.with("Location",
                compound(node.get("Location")).with("D", new IntValue(1))));
        CompoundValue invalidIndex = exact.with("RailGraphs", listOf((byte) 10,
                graph.with("Nodes", new ListValue((byte) 10, nodes))));
        Analysis analysis = RingTrackMigration.analyze(invalidIndex, SCHEMA);
        assertEquals(Outcome.CONFLICT, analysis.outcome());
        assertSame(invalidIndex, analysis.candidate());
    }

    @Test
    void exactCreateBezierPositionsFailClosedBeforeStraightMigration() {
        CompoundValue curved = transformFirstEdgeData(normalGraph(), edge -> edge
                .with("Girder", new ByteValue((byte) 0))
                .with("Primary", new ByteValue((byte) 1))
                .with("Positions", listOf((byte) 10,
                        compoundOf("X", new IntValue(0), "Y", new IntValue(120), "Z", new IntValue(0)),
                        compoundOf("X", new IntValue(4), "Y", new IntValue(120), "Z", new IntValue(4))))
                .with("Starts", listOf((byte) 10, vector(0, 120, 0), vector(4, 120, 4)))
                .with("Axes", listOf((byte) 10, vector(1, 0, 0), vector(-1, 0, 0)))
                .with("Normals", listOf((byte) 10, vector(0, 1, 0), vector(0, 1, 0))));
        assertConflict(curved, "unsupported-curved-edge");
    }

    @Test
    void frozenHighShapeMergesAliasesWithCanonicalOwnersAndDirectedWinding() throws IOException {
        CompoundValue source = highDuplicateGraph("create:andesite", false, false);
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);

        assertEquals(Outcome.MIGRATABLE, analysis.outcome(), analysis.diagnostics().toString());
        assertTrue(analysis.changesOwnership());
        assertEquals(new RingTrackMigration.Summary(2, 6, 8, 1, 3, 4, 3, 2), analysis.summary());
        assertEquals(List.of("canonical-aliases", "canonical-node-repair",
                        "schema-required", "directed-winding"),
                analysis.diagnostics().stream().map(RingTrackMigration.Diagnostic::code).toList());

        ListValue graphs = list(analysis.candidate(), "RailGraphs");
        assertEquals(1, graphs.values().size());
        CompoundValue graph = compound(graphs.values().get(0));
        assertArrayEquals(GRAPH_B, intArray(graph, "Id"));
        ListValue nodes = list(graph, "Nodes");
        assertEquals(List.of(0, 10, 4_088), nodes.values().stream()
                .map(RingTrackMigrationTest::compound)
                .map(node -> compound(node.get("Location")))
                .map(location -> ((IntValue) location.get("X")).value()).toList());
        assertEquals(List.of(-1, 0, 0, 1), windings(nodes));
        assertEquals(1, list(analysis.candidate(), "SignalBlocks").values().size());

        Analysis idempotent = RingTrackMigration.analyze(analysis.candidate(), SCHEMA);
        assertEquals(Outcome.READY, idempotent.outcome());
        assertEquals(analysis.candidate(), idempotent.candidate());
        // Encode the identical graph using the 1.21.1 position and schema fields
        // to cross-check against the frozen upstream byte stream.
        var marker = compound(analysis.candidate().get(RingTrackCompatibilityFields.ROOT_SCHEMA));
        List<Value> referenceNodes = new ArrayList<>();
        for (Value raw : nodes.values()) {
            var node = compound(raw);
            var position = compound(node.get("Location"));
            var xyz = new int[] {((IntValue) position.get("X")).value(),
                    ((IntValue) position.get("Y")).value(), ((IntValue) position.get("Z")).value()};
            referenceNodes.add(node.with("Location", position.without("X").without("Y")
                    .without("Z").with("Pos", new IntArrayValue(xyz))));
        }
        var reference = analysis.candidate().with(RingTrackCompatibilityFields.ROOT_SCHEMA,
                marker.with(RingTrackCompatibilityFields.CREATE_VERSION, new StringValue("6.0.10")))
                .with("RailGraphs", listOf((byte) 10, graph.with("Nodes", new ListValue((byte) 10, referenceNodes))));
        assertEquals("46b0c3c4e7aff5c7829cc5aa006f957671dc7b19ca9474afd182c27d0ae59eff",
                sha256(RingTrackNbt.write(reference)));
    }

    @Test
    void conflictingMirrorsFailClosedWithoutProducingAPartialTree() {
        CompoundValue source = highDuplicateGraph("create:brass", false, false);
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(Outcome.CONFLICT, analysis.outcome());
        assertSame(source, analysis.candidate());
        assertEquals("conflicting-edge-data", analysis.diagnostics().get(0).code());
    }

    @Test
    void onlyQualifiedSignalBlockGraphReferencesAreRewritten() {
        CompoundValue unsupported = highDuplicateGraph("create:andesite", false, false)
                .with("UnknownMetadata", new IntArrayValue(GRAPH_A));
        assertConflict(unsupported, "unsupported-graph-reference");

        CompoundValue preserved = highDuplicateGraph("create:andesite", false, false)
                .with("UnknownMetadata", new IntArrayValue(GRAPH_B));
        Analysis analysis = RingTrackMigration.analyze(preserved, SCHEMA);
        assertEquals(Outcome.MIGRATABLE, analysis.outcome(), analysis.diagnostics().toString());
        assertArrayEquals(GRAPH_B, intArray(analysis.candidate(), "UnknownMetadata"));

        List<Value> signals = new ArrayList<>(list(
                highDuplicateGraph("create:andesite", false, false), "SignalBlocks").values());
        signals.set(0, compound(signals.get(0)).with("Id", new StringValue("not-a-uuid")));
        CompoundValue malformed = highDuplicateGraph("create:andesite", false, false)
                .with("SignalBlocks", new ListValue((byte) 10, signals));
        assertConflict(malformed, "malformed-graph-reference");
    }

    @Test
    void signalFallbackGroupsCoalesceOnlyWithExactNormalizedMetadata() {
        CompoundValue equivalent = highDuplicateGraph("create:andesite", false, false);
        Analysis coalesced = RingTrackMigration.analyze(equivalent, SCHEMA);
        assertEquals(Outcome.MIGRATABLE, coalesced.outcome(), coalesced.diagnostics().toString());
        assertEquals(1, list(coalesced.candidate(), "SignalBlocks").values().size());
        assertEquals(Outcome.READY,
                RingTrackMigration.analyze(coalesced.candidate(), SCHEMA).outcome());

        List<UnaryOperator<CompoundValue>> conflicts = List.of(
                signal -> signal.with("Color", new StringValue("RED")),
                signal -> signal.with("Connected", listOf((byte) 11,
                        new IntArrayValue(new int[] {9, 8, 7, 6}))),
                signal -> signal.with("UnknownMetadata", new StringValue("different")));
        for (UnaryOperator<CompoundValue> conflict : conflicts) {
            CompoundValue source = transformSecondSignal(equivalent, conflict);
            assertConflict(source, "conflicting-signal-block-group");
        }
    }

    @Test
    void signalBlockSourceIdsMustBeUniqueBeforeRemapping() {
        CompoundValue source = highDuplicateGraph("create:andesite", false, false);
        List<Value> signals = new ArrayList<>(list(source, "SignalBlocks").values());
        CompoundValue first = compound(signals.get(0));
        signals.set(1, compound(signals.get(1)).with("Id", first.get("Id")));
        assertConflict(source.with("SignalBlocks", new ListValue((byte) 10, signals)),
                "duplicate-signal-block-id");
    }

    @Test
    void independentSignalGroupsRemainIndependentWhileFallbacksRequireGraphs() {
        CompoundValue source = normalGraph();
        List<Value> signals = new ArrayList<>(list(source, "SignalBlocks").values());
        int[] independentId = {9, 8, 7, 6};
        signals.add(compoundOf(
                "Color", new StringValue("BLUE"),
                "Connected", listOf((byte) 11),
                "Fallback", new ByteValue((byte) 0),
                "Id", new IntArrayValue(independentId)));
        CompoundValue independent = source.with(
                "SignalBlocks", new ListValue((byte) 10, signals));
        Analysis analysis = RingTrackMigration.analyze(independent, SCHEMA);
        assertEquals(Outcome.MIGRATABLE, analysis.outcome(), analysis.diagnostics().toString());
        assertEquals(2, list(analysis.candidate(), "SignalBlocks").values().size());
        assertArrayEquals(independentId, intArray(compound(
                list(analysis.candidate(), "SignalBlocks").values().get(1)), "Id"));
        assertEquals(Outcome.READY,
                RingTrackMigration.analyze(analysis.candidate(), SCHEMA).outcome());

        signals.set(1, compound(signals.get(1)).with("Fallback", new ByteValue((byte) 1)));
        assertConflict(source.with("SignalBlocks", new ListValue((byte) 10, signals)),
                "dangling-fallback-graph");
    }

    @Test
    void duplicateGraphAndCanonicalOwnerIdentitiesFailBeforeRemapping() {
        CompoundValue source = highDuplicateGraph("create:andesite", false, false);
        List<Value> graphs = new ArrayList<>(list(source, "RailGraphs").values());
        graphs.set(1, compound(graphs.get(1)).with("Id", new IntArrayValue(GRAPH_A)));
        assertConflict(source.with("RailGraphs", new ListValue((byte) 10, graphs)),
                "duplicate-graph-uuid");

        CompoundValue normal = normalGraph();
        CompoundValue graph = compound(list(normal, "RailGraphs").values().get(0));
        List<Value> nodes = new ArrayList<>(list(graph, "Nodes").values());
        CompoundValue first = compound(nodes.get(0));
        CompoundValue second = compound(nodes.get(1));
        nodes.set(1, second.with("Location", compound(second.get("Location")).with(
                "X", compound(first.get("Location")).get("X"))));
        CompoundValue duplicateOwner = normal.with("RailGraphs", listOf((byte) 10,
                graph.with("Nodes", new ListValue((byte) 10, nodes))));
        assertConflict(duplicateOwner, "duplicate-canonical-owner");
    }

    @Test
    void duplicateDirectedEdgeKeysAreRejectedDeterministically() {
        CompoundValue source = normalGraph();
        CompoundValue graph = compound(list(source, "RailGraphs").values().get(0));
        List<Value> nodes = new ArrayList<>(list(graph, "Nodes").values());
        CompoundValue first = compound(nodes.get(0));
        ListValue connections = list(first, "Connections");
        List<Value> duplicated = new ArrayList<>(connections.values());
        duplicated.add(connections.values().get(0));
        nodes.set(0, first.with("Connections", new ListValue((byte) 10, duplicated)));
        CompoundValue ambiguous = source.with("RailGraphs", listOf((byte) 10,
                graph.with("Nodes", new ListValue((byte) 10, nodes))));
        assertConflict(ambiguous, "duplicate-directed-edge");
    }

    @Test
    void singleGraphAliasIsCanonicalizedWithoutInventingASecondOwner() {
        CompoundValue source = root(List.of(graph(GRAPH_A, -7_274_752,
                new int[] {0, 10, -8},
                List.of(new int[] {0, 1}, new int[] {1, 0},
                        new int[] {0, 2}, new int[] {2, 0}),
                "create:andesite", false)), false);
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(Outcome.MIGRATABLE, analysis.outcome());
        assertEquals(new RingTrackMigration.Summary(1, 3, 4, 1, 3, 4, 0, 2), analysis.summary());
        assertEquals(List.of("canonical-node-repair", "schema-required", "directed-winding"),
                analysis.diagnostics().stream().map(RingTrackMigration.Diagnostic::code).toList());
        assertEquals(List.of(0, 10, 4_088), list(compound(list(
                analysis.candidate(), "RailGraphs").values().get(0)), "Nodes").values().stream()
                .map(RingTrackMigrationTest::compound)
                .map(node -> compound(node.get("Location")))
                .map(location -> ((IntValue) location.get("X")).value()).toList());
    }

    @Test
    void trainAndPointReferencesRemainExplicitlyDeferredAndFailClosed() {
        CompoundValue trains = highDuplicateGraph("create:andesite", true, false);
        Analysis trainAnalysis = RingTrackMigration.analyze(trains, SCHEMA);
        assertEquals(Outcome.CONFLICT, trainAnalysis.outcome());
        assertSame(trains, trainAnalysis.candidate());
        assertEquals("unsupported-train-references", trainAnalysis.diagnostics().get(0).code());

        CompoundValue points = highDuplicateGraph("create:andesite", false, true);
        Analysis pointAnalysis = RingTrackMigration.analyze(points, SCHEMA);
        assertEquals(Outcome.CONFLICT, pointAnalysis.outcome());
        assertSame(points, pointAnalysis.candidate());
        assertEquals("unsupported-edge-points", pointAnalysis.diagnostics().get(0).code());
    }

    @Test
    void malformedAndMissingReverseEdgesFailClosed() {
        CompoundValue malformed = compoundOf("RailGraphs", listOf((byte) 10),
                "DimensionPalette", listOf((byte) 10),
                "SignalBlocks", listOf((byte) 10), "Trains", listOf((byte) 10));
        Analysis malformedResult = RingTrackMigration.analyze(malformed, SCHEMA);
        assertEquals(Outcome.CONFLICT, malformedResult.outcome());
        assertSame(malformed, malformedResult.candidate());

        CompoundValue graph = normalGraph();
        CompoundValue onlyGraph = compound(list(graph, "RailGraphs").values().get(0));
        List<Value> nodes = new ArrayList<>(list(onlyGraph, "Nodes").values());
        CompoundValue second = compound(nodes.get(1)).without("Connections");
        nodes.set(1, second);
        CompoundValue noReverse = graph.with("RailGraphs", listOf((byte) 10,
                onlyGraph.with("Nodes", new ListValue((byte) 10, nodes))));
        Analysis missingReverse = RingTrackMigration.analyze(noReverse, SCHEMA);
        assertEquals(Outcome.CONFLICT, missingReverse.outcome());
        assertEquals("missing-reverse-edge", missingReverse.diagnostics().get(0).code());
    }

    @Test
    void optionalFrozenE1ADryRunReadsButNeverWritesTheExactDat() throws Exception {
        String raw = System.getProperty("ringworld.trackMigrationDryRun");
        if (raw == null || raw.isBlank()) raw = System.getenv("RINGWORLD_TRACK_MIGRATION_DRY_RUN");
        if (raw == null || raw.isBlank()) return;
        Path path = Path.of(raw).toAbsolutePath().normalize();
        byte[] before = Files.readAllBytes(path);
        assertEquals("0a633d34796258f290a70df9028c16ae9a173fda1330a98c78de68f233bf57a8",
                sha256(before));

        CompoundValue source = RingTrackNbt.readCompressed(path);
        CompoundValue payload = source.get("DimensionPalette") == null
                ? compound(source.get("data")) : source;
        System.out.println("[track-migration-e1c1-signal-source] "
                + graphSignalSummary(payload));
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        byte[] serializedCandidate = RingTrackNbt.write(analysis.candidate());
        CompoundValue candidatePayload = analysis.candidate().get("DimensionPalette") == null
                ? compound(analysis.candidate().get("data")) : analysis.candidate();

        assertEquals(Outcome.MIGRATABLE, analysis.outcome(), analysis.diagnostics().toString());
        assertEquals(new RingTrackMigration.Summary(2, 6, 8, 1, 3, 4, 3, 2), analysis.summary());
        assertEquals(Outcome.READY,
                RingTrackMigration.analyze(analysis.candidate(), SCHEMA).outcome());
        assertArrayEquals(before, Files.readAllBytes(path));
        System.out.println("[track-migration-e1c1] source=" + path
                + " sourceSha256=" + sha256(before)
                + " outcome=" + analysis.outcome()
                + " sourceGraphs=2 canonicalGraphs=1 sourceNodes=6 canonicalNodes=3"
                + " sourceDirectedEdges=8 canonicalDirectedEdges=4 aliasGroups=3"
                + " nonzeroDirectedWindings=2 candidateNbtSha256=" + sha256(serializedCandidate)
                + " sourceUnchanged=true candidateSignals="
                + graphSignalSummary(candidatePayload));
    }

    private static CompoundValue normalGraph() {
        CompoundValue graph = graph(GRAPH_A, -65_470, new int[] {1_042, 1_024},
                List.of(new int[] {0, 1}, new int[] {1, 0}), "create:andesite", false);
        return root(List.of(graph), false);
    }

    private static CompoundValue highDuplicateGraph(
            String secondMaterial, boolean train, boolean point) {
        CompoundValue first = graph(GRAPH_A, -7_274_752, new int[] {0, 10, -8},
                List.of(new int[] {0, 1}, new int[] {1, 0}, new int[] {0, 2}, new int[] {2, 0}),
                "create:andesite", point);
        CompoundValue second = graph(GRAPH_B, -11_665_664, new int[] {4_096, 4_088, 4_106},
                List.of(new int[] {0, 1}, new int[] {1, 0}, new int[] {0, 2}, new int[] {2, 0}),
                secondMaterial, point);
        return root(List.of(first, second), train);
    }

    private static CompoundValue root(List<CompoundValue> graphs, boolean train) {
        List<Value> graphValues = new ArrayList<>(graphs);
        List<Value> signalBlocks = new ArrayList<>();
        for (CompoundValue graph : graphs) signalBlocks.add(compoundOf(
                "Color", new StringValue("YELLOW"),
                "Connected", listOf((byte) 11),
                "Fallback", new ByteValue((byte) 1),
                "Id", graph.get("Id")));
        ListValue trains = train
                ? listOf((byte) 10, compoundOf("Graph", graphs.get(0).get("Id")))
                : listOf((byte) 10);
        return compoundOf(
                "DimensionPalette", listOf((byte) 10,
                        compoundOf("Id", new StringValue("minecraft:overworld"))),
                "RailGraphs", new ListValue((byte) 10, graphValues),
                "SignalBlocks", new ListValue((byte) 10, signalBlocks),
                "Trains", trains);
    }

    private static CompoundValue graph(
            int[] id, int color, int[] nodeX, List<int[]> connections,
            String material, boolean point) {
        List<List<Value>> outgoing = new ArrayList<>();
        for (int ignored : nodeX) outgoing.add(new ArrayList<>());
        for (int[] connection : connections) outgoing.get(connection[0]).add(compoundOf(
                "To", new IntValue(connection[1]),
                "EdgeData", compoundOf(
                        "Material", new StringValue(material),
                        "Signals", compoundOf("PassiveGroup", new ByteValue((byte) 1)))));
        List<Value> nodes = new ArrayList<>();
        for (int index = 0; index < nodeX.length; index++) {
            CompoundValue node = compoundOf(
                    "Location", compoundOf("D", new IntValue(0),
                            "X", new IntValue(nodeX[index]), "Y", new IntValue(240), "Z", new IntValue(265)),
                    "Normal", new ListValue((byte) 6, List.of(
                            new DoubleValue(0), new DoubleValue(1), new DoubleValue(0))));
            if (!outgoing.get(index).isEmpty()) node = node.with("Connections",
                    new ListValue((byte) 10, outgoing.get(index)));
            nodes.add(node);
        }
        ListValue stations = point
                ? listOf((byte) 10, compoundOf("Id", new IntArrayValue(new int[] {9, 8, 7, 6})))
                : listOf((byte) 10);
        return compoundOf(
                "Color", new IntValue(color),
                "Id", new IntArrayValue(id),
                "Nodes", new ListValue((byte) 10, nodes),
                "Points", compoundOf(
                        "create:observer", listOf((byte) 10),
                        "create:signal", listOf((byte) 10),
                        "create:station", stations));
    }

    private static List<Integer> windings(ListValue nodes) {
        List<Integer> result = new ArrayList<>();
        for (Value nodeValue : nodes.values()) {
            CompoundValue node = compound(nodeValue);
            if (!(node.get("Connections") instanceof ListValue connections)) continue;
            for (Value connectionValue : connections.values()) {
                CompoundValue edgeData = compound(compound(connectionValue).get("EdgeData"));
                result.add(((IntValue) edgeData.get(
                        RingTrackCompatibilityFields.EDGE_X_WINDING)).value());
            }
        }
        return result.stream().sorted().toList();
    }

    @Test
    void optionalFreshRuntimeSaveIsAnExactSemanticNoOp() throws Exception {
        String raw = System.getenv("RINGWORLD_TRACK_RUNTIME_SAVE");
        if (raw == null || raw.isBlank()) return;
        Path path = Path.of(raw).toAbsolutePath().normalize();
        byte[] before = Files.readAllBytes(path);
        CompoundValue source = RingTrackNbt.readCompressed(path);
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(Outcome.READY, analysis.outcome(), analysis.diagnostics().toString());
        assertSame(source, analysis.candidate());
        assertArrayEquals(before, Files.readAllBytes(path));
        System.out.println("[track-migration-c2-runtime] source=" + path
                + " sourceSha256=" + sha256(before)
                + " outcome=READY semanticNoOp=true sourceUnchanged=true");
    }

    private static CompoundValue migrated(CompoundValue source) {
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(Outcome.MIGRATABLE, analysis.outcome(), analysis.diagnostics().toString());
        return analysis.candidate();
    }

    private static void assertConflict(CompoundValue source, String code) {
        Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(Outcome.CONFLICT, analysis.outcome(), analysis.diagnostics().toString());
        assertSame(source, analysis.candidate());
        assertEquals(code, analysis.diagnostics().get(0).code());
    }

    private static CompoundValue transformFirstEdgeData(
            CompoundValue source, UnaryOperator<CompoundValue> transform) {
        List<Value> graphs = new ArrayList<>(list(source, "RailGraphs").values());
        CompoundValue graph = compound(graphs.get(0));
        List<Value> nodes = new ArrayList<>(list(graph, "Nodes").values());
        for (int nodeIndex = 0; nodeIndex < nodes.size(); nodeIndex++) {
            CompoundValue node = compound(nodes.get(nodeIndex));
            if (!(node.get("Connections") instanceof ListValue connections)
                    || connections.values().isEmpty()) continue;
            List<Value> rewritten = new ArrayList<>(connections.values());
            CompoundValue connection = compound(rewritten.get(0));
            rewritten.set(0, connection.with("EdgeData",
                    transform.apply(compound(connection.get("EdgeData")))));
            nodes.set(nodeIndex, node.with("Connections", new ListValue((byte) 10, rewritten)));
            graphs.set(0, graph.with("Nodes", new ListValue((byte) 10, nodes)));
            return source.with("RailGraphs", new ListValue((byte) 10, graphs));
        }
        throw new AssertionError("fixture has no directed edge");
    }

    private static CompoundValue transformSecondSignal(
            CompoundValue source, UnaryOperator<CompoundValue> transform) {
        List<Value> signals = new ArrayList<>(list(source, "SignalBlocks").values());
        if (signals.size() < 2) throw new AssertionError("fixture has fewer than two signals");
        signals.set(1, transform.apply(compound(signals.get(1))));
        return source.with("SignalBlocks", new ListValue((byte) 10, signals));
    }

    private static String graphSignalSummary(CompoundValue payload) {
        List<String> graphs = list(payload, "RailGraphs").values().stream()
                .map(RingTrackMigrationTest::compound)
                .map(graph -> "{id=" + Arrays.toString(intArray(graph, "Id"))
                        + ",color=" + graph.get("Color") + "}")
                .toList();
        List<String> signals = list(payload, "SignalBlocks").values().stream()
                .map(RingTrackMigrationTest::compound)
                .map(signal -> "{id=" + Arrays.toString(intArray(signal, "Id"))
                        + ",fallback=" + signal.get("Fallback")
                        + ",color=" + signal.get("Color")
                        + ",connected=" + signal.get("Connected")
                        + ",keys=" + signal.values().keySet() + "}")
                .toList();
        return "graphs=" + graphs + " signals=" + signals;
    }

    private static CompoundValue compoundOf(Object... entries) {
        LinkedHashMap<String, Value> values = new LinkedHashMap<>();
        for (int index = 0; index < entries.length; index += 2)
            values.put((String) entries[index], (Value) entries[index + 1]);
        return new CompoundValue(values);
    }

    private static CompoundValue vector(double x, double y, double z) {
        return compoundOf(
                "X", new DoubleValue(x),
                "Y", new DoubleValue(y),
                "Z", new DoubleValue(z));
    }

    private static ListValue listOf(byte type, Value... values) {
        return new ListValue(type, List.of(values));
    }

    private static CompoundValue compound(Value value) {
        return (CompoundValue) value;
    }

    private static ListValue list(CompoundValue value, String key) {
        return (ListValue) value.get(key);
    }

    private static int[] intArray(CompoundValue value, String key) {
        return ((IntArrayValue) value.get(key)).value();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
