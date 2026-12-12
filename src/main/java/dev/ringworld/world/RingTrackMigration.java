package dev.ringworld.world;

import dev.ringworld.world.RingTrackCoordinates.DirectedEdge;
import dev.ringworld.world.RingTrackCoordinates.NodeKey;
import dev.ringworld.world.RingTrackNbt.ByteValue;
import dev.ringworld.world.RingTrackNbt.CompoundValue;
import dev.ringworld.world.RingTrackNbt.IntArrayValue;
import dev.ringworld.world.RingTrackNbt.IntValue;
import dev.ringworld.world.RingTrackNbt.ListValue;
import dev.ringworld.world.RingTrackNbt.StringValue;
import dev.ringworld.world.RingTrackNbt.Value;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;

/**
 * Immutable, fail-closed analyzer/serializer for Create 6.0.10 railway saved data.
 *
 * <p>E1C1 intentionally supports the graph-only shape proven by the E1A
 * fixture. A migration involving trains, nonempty edge-point collections, or
 * conflicting graph data is classified as a conflict rather than partially
 * rewritten. Later runtime milestones may widen that reviewed surface.</p>
 */
public final class RingTrackMigration {
    private RingTrackMigration() {}

    public enum Outcome {
        READY,
        MIGRATABLE,
        CONFLICT
    }

    public record Diagnostic(String code, String message) {
        public Diagnostic {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(message, "message");
        }
    }

    public record Summary(
            int sourceGraphs,
            int sourceNodes,
            int sourceDirectedEdges,
            int canonicalGraphs,
            int canonicalNodes,
            int canonicalDirectedEdges,
            int aliasGroups,
            int nonzeroDirectedWindings) {}

    public record Analysis(
            Outcome outcome,
            CompoundValue source,
            CompoundValue candidate,
            Summary summary,
            List<Diagnostic> diagnostics) {
        public Analysis {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(candidate, "candidate");
            Objects.requireNonNull(summary, "summary");
            diagnostics = List.copyOf(diagnostics);
            if (outcome == Outcome.CONFLICT && candidate != source)
                throw new IllegalArgumentException("conflicting analysis must retain exact source identity");
        }

        public boolean changesOwnership() {
            return summary.sourceGraphs() != summary.canonicalGraphs()
                    || summary.sourceNodes() != summary.canonicalNodes();
        }
    }

    public static Analysis analyze(
            CompoundValue source, RingTrackCompatibilitySchema schema) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(schema, "schema");
        if (source.get("DimensionPalette") == null && source.get("data") instanceof CompoundValue payload) {
            Analysis nested = analyze(payload, schema);
            if (nested.outcome() == Outcome.CONFLICT) {
                return new Analysis(Outcome.CONFLICT, source, source,
                        nested.summary(), nested.diagnostics());
            }
            CompoundValue candidate = source.with("data", nested.candidate());
            boolean ready = candidate.equals(source);
            return new Analysis(ready ? Outcome.READY : Outcome.MIGRATABLE,
                    source, ready ? source : candidate, nested.summary(), nested.diagnostics());
        }
        try {
            return analyzeChecked(source, schema);
        } catch (Conflict conflict) {
            Summary summary = conflict.summary != null ? conflict.summary
                    : new Summary(0, 0, 0, 0, 0, 0, 0, 0);
            return new Analysis(Outcome.CONFLICT, source, source, summary,
                    List.of(new Diagnostic(conflict.code, conflict.getMessage())));
        } catch (RuntimeException malformed) {
            return new Analysis(Outcome.CONFLICT, source, source,
                    new Summary(0, 0, 0, 0, 0, 0, 0, 0),
                    List.of(new Diagnostic("malformed-nbt", malformed.getMessage())));
        }
    }

    private static Analysis analyzeChecked(
            CompoundValue source, RingTrackCompatibilitySchema schema) {
        boolean exactSchema = validateExistingSchema(source, schema);
        if (!exactSchema && containsField(source, RingTrackCompatibilityFields.EDGE_X_WINDING))
            throw new Conflict("foreign-winding",
                    RingTrackCompatibilityFields.EDGE_X_WINDING + " exists without "
                            + RingTrackCompatibilityFields.ROOT_SCHEMA, null);
        List<String> dimensions = dimensions(source);
        List<Graph> graphs = graphs(source, dimensions, schema, exactSchema);
        validateSourceIdentity(graphs);
        int sourceNodes = graphs.stream().mapToInt(graph -> graph.nodes.size()).sum();
        int sourceEdges = graphs.stream().mapToInt(graph -> graph.edges.size()).sum();
        int aliases = aliasGroupCount(graphs);
        if (exactSchema && aliases > 0)
            throw new Conflict("duplicate-canonical-owner",
                    "exact-schema graphs contain duplicate canonical physical owners", null);
        long noncanonicalNodes = graphs.stream().flatMap(graph -> graph.nodes.stream())
                .filter(node -> !node.raw.equals(node.canonical)).count();
        boolean ownershipRepair = aliases > 0 || noncanonicalNodes > 0;
        Summary preliminary = new Summary(graphs.size(), sourceNodes, sourceEdges,
                graphs.size(), sourceNodes, sourceEdges, aliases, 0);

        if (ownershipRepair && !list(source, "Trains").values().isEmpty())
            throw new Conflict("unsupported-train-references",
                    "graph aliases cannot be migrated before the Train reference model is qualified",
                    preliminary);
        if (ownershipRepair && graphs.stream().anyMatch(graph -> !graph.pointsAreEmpty))
            throw new Conflict("unsupported-edge-points",
                    "graph aliases with stations, signals, or observers require the E1C4 reference pass",
                    preliminary);
        if (!exactSchema && graphs.stream().flatMap(graph -> graph.edges.stream())
                .anyMatch(edge -> edge.edgeData.get("Positions") != null))
            throw new Conflict("unsupported-curved-edge",
                    "Bezier edge migration is deferred until the E1C3 TrackBlockEntity audit", preliminary);

        if (exactSchema) {
            Map<UuidKey, UuidKey> identityRemap = new HashMap<>();
            int nonzeroWindings = 0;
            for (Graph graph : graphs) {
                validateReverseEdges(graph.edges, schema);
                identityRemap.put(graph.id, graph.id);
                nonzeroWindings += (int) graph.edges.stream()
                        .filter(edge -> edge.winding != 0).count();
            }
            CompoundValue validated = rewriteQualifiedGraphReferences(source, identityRemap);
            if (!validated.equals(source))
                throw new Conflict("exact-schema-rewrite",
                        "an exact-schema save cannot require ownership or reference rewriting",
                        preliminary);
            Summary readySummary = new Summary(
                    graphs.size(), sourceNodes, sourceEdges,
                    graphs.size(), sourceNodes, sourceEdges, 0, nonzeroWindings);
            return new Analysis(Outcome.READY, source, source, readySummary, List.of());
        }

        List<List<Graph>> components = components(graphs);
        List<MergedGraph> mergedComponents = new ArrayList<>();
        for (List<Graph> component : components) {
            mergedComponents.add(merge(component, schema));
        }
        Map<UuidKey, UuidKey> graphRemap = new HashMap<>();
        List<CompoundValue> migratedGraphs = new ArrayList<>();
        int canonicalNodes = 0;
        int canonicalEdges = 0;
        int nonzeroWindings = 0;
        for (MergedGraph merged : mergedComponents) {
            for (UuidKey member : merged.members) {
                if (graphRemap.putIfAbsent(member, merged.survivor) != null)
                    throw new Conflict("duplicate-graph-uuid",
                            "graph UUID participates in more than one canonical component: " + member,
                            preliminary);
            }
            migratedGraphs.add(merged.tag);
            canonicalNodes += merged.nodeCount;
            canonicalEdges += merged.edgeCount;
            nonzeroWindings += merged.nonzeroWindings;
        }
        migratedGraphs.sort(Comparator.comparing(graph -> uuid(graph, "Id")));

        CompoundValue candidate = source.with("RailGraphs", new ListValue((byte) 10,
                new ArrayList<>(migratedGraphs)));
        candidate = rewriteQualifiedGraphReferences(candidate, graphRemap);
        candidate = candidate.with(RingTrackCompatibilityFields.ROOT_SCHEMA, schemaTag(schema));

        Summary summary = new Summary(graphs.size(), sourceNodes, sourceEdges,
                migratedGraphs.size(), canonicalNodes, canonicalEdges, aliases, nonzeroWindings);
        boolean ready = candidate.equals(source);
        List<Diagnostic> diagnostics = new ArrayList<>();
        if (aliases > 0) diagnostics.add(new Diagnostic("canonical-aliases",
                aliases + " canonical node alias groups collapse into unique owners"));
        if (noncanonicalNodes > 0) diagnostics.add(new Diagnostic("canonical-node-repair",
                noncanonicalNodes + " raw node owners move into the canonical half-block plane"));
        if (!exactSchema) diagnostics.add(new Diagnostic(
                "schema-required", "the exact RingWorld/Create compatibility schema is absent"));
        if (nonzeroWindings > 0) diagnostics.add(new Diagnostic("directed-winding",
                nonzeroWindings + " directed edges require explicit nonzero X winding"));
        return new Analysis(ready ? Outcome.READY : Outcome.MIGRATABLE,
                source, ready ? source : candidate, summary, diagnostics);
    }

    private static boolean validateExistingSchema(
            CompoundValue source, RingTrackCompatibilitySchema expected) {
        Value raw = source.get(RingTrackCompatibilityFields.ROOT_SCHEMA);
        if (raw == null) return false;
        if (!(raw instanceof CompoundValue marker))
            throw new Conflict("malformed-schema",
                    RingTrackCompatibilityFields.ROOT_SCHEMA + " must be an exact compound", null);
        Set<String> requiredKeys = Set.of(
                RingTrackCompatibilityFields.SCHEMA,
                RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                RingTrackCompatibilityFields.CREATE_VERSION);
        if (!marker.values().keySet().equals(requiredKeys))
            throw new Conflict("malformed-schema",
                    RingTrackCompatibilityFields.ROOT_SCHEMA + " must contain exactly "
                            + requiredKeys, null);
        if (!(marker.get(RingTrackCompatibilityFields.SCHEMA) instanceof IntValue schemaValue)
                || !(marker.get(RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS)
                        instanceof IntValue circumferenceValue)
                || !(marker.get(RingTrackCompatibilityFields.CREATE_VERSION)
                        instanceof StringValue createValue))
            throw new Conflict("malformed-schema",
                    RingTrackCompatibilityFields.ROOT_SCHEMA + " has an invalid field type", null);
        if (schemaValue.value() != expected.schemaVersion()
                || circumferenceValue.value() != expected.circumferenceBlocks()
                || !createValue.value().equals(expected.createVersion()))
            throw new Conflict("schema-mismatch",
                    "saved RingWorld/Create schema does not match " + expected, null);
        return true;
    }

    private static boolean containsField(Value value, String field) {
        if (value instanceof CompoundValue compound) {
            if (compound.values().containsKey(field)) return true;
            return compound.values().values().stream().anyMatch(child -> containsField(child, field));
        }
        if (value instanceof ListValue list)
            return list.values().stream().anyMatch(child -> containsField(child, field));
        return false;
    }

    private static List<String> dimensions(CompoundValue root) {
        List<String> dimensions = new ArrayList<>();
        Set<String> unique = new LinkedHashSet<>();
        for (Value value : list(root, "DimensionPalette").values()) {
            String dimension = string(compound(value, "dimension palette entry"), "Id");
            if (!unique.add(dimension))
                throw new Conflict("duplicate-dimension-palette-entry",
                        "DimensionPalette contains duplicate identity " + dimension, null);
            dimensions.add(dimension);
        }
        if (dimensions.isEmpty()) throw new IllegalArgumentException("empty DimensionPalette");
        return List.copyOf(dimensions);
    }

    private static List<Graph> graphs(
            CompoundValue root, List<String> dimensions, RingTrackCompatibilitySchema schema,
            boolean exactSchema) {
        List<Graph> result = new ArrayList<>();
        for (Value graphValue : list(root, "RailGraphs").values()) {
            CompoundValue tag = compound(graphValue, "rail graph");
            UuidKey id = uuid(tag, "Id");
            List<Node> nodes = new ArrayList<>();
            for (Value nodeValue : list(tag, "Nodes").values()) {
                CompoundValue nodeTag = compound(nodeValue, "track node");
                CompoundValue location = compound(required(nodeTag, "Location"), "node location");
                int[] position = intArray(location, "Pos", 3);
                int dimensionIndex = integer(location, "D", 0);
                if (dimensionIndex < 0 || dimensionIndex >= dimensions.size())
                    throw new IllegalArgumentException("node dimension index is out of range");
                int yOffset = integer(location, "YO", 0);
                NodeKey raw = new NodeKey(position[0], position[1], position[2],
                        dimensions.get(dimensionIndex), yOffset);
                NodeKey canonical = "minecraft:overworld".equals(raw.dimension())
                        ? RingTrackCoordinates.canonical(raw, schema.circumferenceHalfBlocks()) : raw;
                if (exactSchema && !raw.equals(canonical))
                    throw new Conflict("noncanonical-schema-owner",
                            "an exact-schema graph contains a noncanonical node owner: " + raw, null);
                nodes.add(new Node(nodeTag, location, raw, canonical));
            }
            List<Edge> edges = new ArrayList<>();
            for (int fromIndex = 0; fromIndex < nodes.size(); fromIndex++) {
                Node from = nodes.get(fromIndex);
                Value connectionsValue = from.tag.get("Connections");
                if (connectionsValue == null) continue;
                for (Value connectionValue : list(connectionsValue, "node connections").values()) {
                    CompoundValue connection = compound(connectionValue, "track connection");
                    int toIndex = integer(connection, "To");
                    if (toIndex < 0 || toIndex >= nodes.size())
                        throw new IllegalArgumentException("connection target is out of range");
                    Node to = nodes.get(toIndex);
                    CompoundValue edgeData = compound(required(connection, "EdgeData"), "edge data");
                    int winding;
                    Value savedWinding = edgeData.get(RingTrackCompatibilityFields.EDGE_X_WINDING);
                    if (exactSchema) {
                        if (!(savedWinding instanceof IntValue windingValue))
                            throw new Conflict(savedWinding == null
                                            ? "missing-winding" : "malformed-winding",
                                    "every exact-schema directed edge requires an integer "
                                            + RingTrackCompatibilityFields.EDGE_X_WINDING, null);
                        winding = windingValue.value();
                        if (winding == Integer.MIN_VALUE)
                            throw new Conflict("invalid-winding-range",
                                    "directed edge winding cannot be reversed exactly", null);
                        new DirectedEdge(from.canonical, to.canonical, winding)
                                .localDeltaXHalf(schema.circumferenceHalfBlocks());
                    } else if (savedWinding != null) {
                        throw new Conflict("foreign-winding",
                                RingTrackCompatibilityFields.EDGE_X_WINDING + " exists without "
                                        + RingTrackCompatibilityFields.ROOT_SCHEMA, null);
                    } else if ("minecraft:overworld".equals(from.raw.dimension())
                            && from.raw.dimension().equals(to.raw.dimension())) {
                        winding = RingTrackCoordinates.canonicalEdge(
                                from.raw, to.raw, schema.circumferenceHalfBlocks()).xWindingLaps();
                    } else {
                        winding = 0;
                    }
                    if (exactSchema && RingTrackCurveNbt.isCurve(edgeData)) {
                        try {
                            RingTrackCurveNbt.validate(edgeData);
                        } catch (IllegalArgumentException malformed) {
                            throw new Conflict("malformed-curved-edge", malformed.getMessage(), null);
                        }
                    }
                    edges.add(new Edge(from.canonical, to.canonical, winding,
                            edgeData.with(RingTrackCompatibilityFields.EDGE_X_WINDING,
                                    new IntValue(winding))));
                }
            }
            CompoundValue points = compound(required(tag, "Points"), "edge point registry");
            boolean pointsEmpty = points.values().values().stream().allMatch(value ->
                    value instanceof ListValue list && list.values().isEmpty());
            result.add(new Graph(id, tag, List.copyOf(nodes), List.copyOf(edges), points, pointsEmpty));
        }
        return List.copyOf(result);
    }

    private static void validateSourceIdentity(List<Graph> graphs) {
        Set<UuidKey> graphIds = new LinkedHashSet<>();
        for (Graph graph : graphs) {
            if (!graphIds.add(graph.id))
                throw new Conflict("duplicate-graph-uuid",
                        "duplicate graph UUID: " + graph.id, null);
            Set<NodeKey> owners = new LinkedHashSet<>();
            for (Node node : graph.nodes) {
                if (!owners.add(node.canonical))
                    throw new Conflict("duplicate-canonical-owner",
                            "one graph has ambiguous canonical node owners at " + node.canonical,
                            null);
            }
            Set<EdgeKey> edges = new LinkedHashSet<>();
            for (Edge edge : graph.edges) {
                EdgeKey key = new EdgeKey(edge.from, edge.to);
                if (!edges.add(key))
                    throw new Conflict("duplicate-directed-edge",
                            "one graph has an ambiguous directed edge key: " + key, null);
            }
        }
    }

    private static int aliasGroupCount(List<Graph> graphs) {
        Map<NodeKey, Integer> ownerCount = new HashMap<>();
        for (Graph graph : graphs) for (Node node : graph.nodes)
            ownerCount.merge(node.canonical, 1, Integer::sum);
        return (int) ownerCount.values().stream().filter(count -> count > 1).count();
    }

    private static List<List<Graph>> components(List<Graph> graphs) {
        Map<NodeKey, List<Graph>> owners = new HashMap<>();
        for (Graph graph : graphs) for (Node node : graph.nodes)
            owners.computeIfAbsent(node.canonical, ignored -> new ArrayList<>()).add(graph);
        Set<Graph> remaining = new LinkedHashSet<>(graphs);
        List<List<Graph>> result = new ArrayList<>();
        while (!remaining.isEmpty()) {
            Graph seed = remaining.iterator().next();
            remaining.remove(seed);
            Queue<Graph> queue = new ArrayDeque<>();
            queue.add(seed);
            List<Graph> component = new ArrayList<>();
            while (!queue.isEmpty()) {
                Graph graph = queue.remove();
                component.add(graph);
                for (Node node : graph.nodes) for (Graph neighbor : owners.get(node.canonical)) {
                    if (remaining.remove(neighbor)) queue.add(neighbor);
                }
            }
            result.add(component);
        }
        return result;
    }

    private static MergedGraph merge(
            List<Graph> graphs, RingTrackCompatibilitySchema schema) {
        Graph survivor = graphs.stream().min(Comparator.comparing(graph -> graph.id)).orElseThrow();
        CompoundValue survivorMetadata = graphMetadata(survivor.tag);
        for (Graph graph : graphs) {
            if (!survivorMetadata.equals(graphMetadata(graph.tag)))
                throw new Conflict("conflicting-graph-metadata",
                        "graphs selected for canonical merge have different unknown metadata", null);
            if (!survivor.points.equals(graph.points))
                throw new Conflict("conflicting-point-registry",
                        "graphs selected for canonical merge have different point registries", null);
        }

        Map<NodeKey, Node> nodes = new LinkedHashMap<>();
        for (Graph graph : graphs) for (Node node : graph.nodes) {
            Node existing = nodes.putIfAbsent(node.canonical, node);
            if (existing != null && !nodeIdentity(existing).equals(nodeIdentity(node)))
                throw new Conflict("conflicting-node-data",
                        "canonical node aliases have non-isomorphic metadata at " + node.canonical, null);
        }

        Map<EdgeKey, Edge> edges = new LinkedHashMap<>();
        for (Graph graph : graphs) for (Edge edge : graph.edges) {
            EdgeKey key = new EdgeKey(edge.from, edge.to);
            Edge existing = edges.putIfAbsent(key, edge);
            if (existing != null && (existing.winding != edge.winding
                    || !existing.edgeData.equals(edge.edgeData)))
                throw new Conflict("conflicting-edge-data",
                        "directed edge aliases disagree at " + key, null);
        }
        validateReverseEdges(edges.values(), schema);

        List<NodeKey> order = new ArrayList<>(nodes.keySet());
        order.sort(NodeKey::compareTo);
        Map<NodeKey, Integer> indices = new HashMap<>();
        for (int index = 0; index < order.size(); index++) indices.put(order.get(index), index);
        Map<NodeKey, List<Edge>> outgoing = new HashMap<>();
        for (Edge edge : edges.values()) outgoing.computeIfAbsent(edge.from, ignored -> new ArrayList<>()).add(edge);

        List<Value> nodeTags = new ArrayList<>();
        for (NodeKey key : order) {
            Node node = nodes.get(key);
            CompoundValue location = node.location.with("Pos", new IntArrayValue(
                    new int[] {key.xHalf(), key.yHalf(), key.zHalf()}));
            CompoundValue nodeTag = node.tag.with("Location", location);
            List<Edge> nodeEdges = new ArrayList<>(outgoing.getOrDefault(key, List.of()));
            nodeEdges.sort(Comparator.comparing((Edge edge) -> edge.to)
                    .thenComparingInt(edge -> edge.winding));
            List<Value> connections = new ArrayList<>();
            for (Edge edge : nodeEdges) {
                connections.add(compoundOf(
                        "To", new IntValue(indices.get(edge.to)),
                        "EdgeData", edge.edgeData));
            }
            nodeTag = nodeEdges.isEmpty() ? nodeTag.without("Connections")
                    : nodeTag.with("Connections", new ListValue((byte) 10, connections));
            nodeTags.add(nodeTag);
        }

        CompoundValue merged = survivor.tag
                .with("Id", survivor.id.toNbt())
                .with("Nodes", new ListValue((byte) 10, nodeTags));
        int nonzero = (int) edges.values().stream().filter(edge -> edge.winding != 0).count();
        return new MergedGraph(merged, order.size(), edges.size(), nonzero,
                survivor.id, graphs.stream().map(graph -> graph.id).toList());
    }

    private static CompoundValue nodeIdentity(Node node) {
        CompoundValue location = node.location.with("Pos", new IntArrayValue(new int[] {
                node.canonical.xHalf(), node.canonical.yHalf(), node.canonical.zHalf()}));
        return node.tag.with("Location", location).without("Connections");
    }

    private static CompoundValue graphMetadata(CompoundValue graph) {
        return graph.without("Id").without("Color").without("Nodes").without("Points");
    }

    private static void validateReverseEdges(
            Collection<Edge> edges, RingTrackCompatibilitySchema schema) {
        Map<EdgeKey, Edge> byKey = new HashMap<>();
        for (Edge edge : edges) byKey.put(new EdgeKey(edge.from, edge.to), edge);
        for (Edge edge : edges) {
            Edge reverse = byKey.get(new EdgeKey(edge.to, edge.from));
            if (reverse == null || reverse.winding != Math.negateExact(edge.winding))
                throw new Conflict("missing-reverse-edge",
                        "directed edge has no exact opposite-winding reverse", null);
            if (!RingTrackCurveNbt.reverseEquivalent(
                    edge.edgeData, reverse.edgeData, schema.circumferenceBlocks()))
                throw new Conflict("conflicting-reverse-edge",
                        "reverse directed edge data is not equivalent", null);
        }
    }

    private static CompoundValue rewriteQualifiedGraphReferences(
            CompoundValue root, Map<UuidKey, UuidKey> remap) {
        Map<UuidKey, UuidKey> losing = new HashMap<>();
        remap.forEach((source, target) -> {
            if (!source.equals(target)) losing.put(source, target);
        });
        scanRootForUnsupportedReferences(root, losing);

        ListValue signalBlocks = list(root, "SignalBlocks");
        if (signalBlocks.elementType() != 10)
            throw new Conflict("malformed-graph-reference",
                    "SignalBlocks must be a compound list", null);

        Set<UuidKey> extantGraphs = new LinkedHashSet<>();
        for (Value graphValue : list(root, "RailGraphs").values())
            extantGraphs.add(uuid(compound(graphValue, "rail graph"), "Id"));

        Set<UuidKey> sourceIds = new LinkedHashSet<>();
        LinkedHashMap<UuidKey, CompoundValue> rewrittenById = new LinkedHashMap<>();
        for (Value value : signalBlocks.values()) {
            CompoundValue signal = compound(value, "SignalBlocks entry");
            UuidKey id;
            try {
                id = uuid(signal, "Id");
            } catch (IllegalArgumentException malformed) {
                throw new Conflict("malformed-graph-reference",
                        "SignalBlocks[*].Id must be an int[4] graph UUID", null);
            }
            if (!sourceIds.add(id))
                throw new Conflict("duplicate-signal-block-id",
                        "legacy SignalBlocks contains duplicate source identity " + id, null);
            Value fallbackValue = signal.get("Fallback");
            if (!(fallbackValue instanceof ByteValue fallback)
                    || (fallback.value() != 0 && fallback.value() != 1))
                throw new Conflict("malformed-graph-reference",
                        "SignalBlocks[*].Fallback must be an NBT byte 0 or 1", null);

            boolean graphOwnedFallback = fallback.value() == 1;
            UuidKey rewrittenId = id;
            if (graphOwnedFallback) {
                rewrittenId = remap.get(id);
                if (rewrittenId == null)
                    throw new Conflict("dangling-fallback-graph",
                            "fallback SignalBlocks identity does not reference a source graph: " + id,
                            null);
                if (!extantGraphs.contains(rewrittenId))
                    throw new Conflict("dangling-fallback-graph",
                            "rewritten fallback SignalBlocks identity has no extant graph: "
                                    + rewrittenId, null);
            }

            CompoundValue normalized = rewrittenId.equals(id)
                    ? signal : signal.with("Id", rewrittenId.toNbt());
            CompoundValue existing = rewrittenById.putIfAbsent(rewrittenId, normalized);
            if (existing != null && !existing.equals(normalized))
                throw new Conflict("conflicting-signal-block-group",
                        "SignalBlocks entries collapse to one identity with different metadata: "
                                + rewrittenId, null);
        }
        return root.with("SignalBlocks",
                new ListValue((byte) 10, new ArrayList<>(rewrittenById.values())));
    }

    private static void scanRootForUnsupportedReferences(
            CompoundValue root, Map<UuidKey, UuidKey> losing) {
        for (Map.Entry<String, Value> entry : root.values().entrySet()) {
            if ("RailGraphs".equals(entry.getKey())) {
                scanQualifiedList(entry.getValue(), "RailGraphs", "Id", losing);
            } else if ("SignalBlocks".equals(entry.getKey())) {
                scanQualifiedList(entry.getValue(), "SignalBlocks", "Id", losing);
            } else {
                scanUnsupportedReference(entry.getValue(), entry.getKey(), losing);
            }
        }
    }

    private static void scanQualifiedList(
            Value value, String path, String qualifiedField, Map<UuidKey, UuidKey> losing) {
        if (!(value instanceof ListValue list)) return;
        for (int index = 0; index < list.values().size(); index++) {
            Value item = list.values().get(index);
            if (!(item instanceof CompoundValue compound)) {
                scanUnsupportedReference(item, path + "[" + index + "]", losing);
                continue;
            }
            for (Map.Entry<String, Value> entry : compound.values().entrySet()) {
                if (!qualifiedField.equals(entry.getKey()))
                    scanUnsupportedReference(entry.getValue(),
                            path + "[" + index + "]." + entry.getKey(), losing);
            }
        }
    }

    private static void scanUnsupportedReference(
            Value value, String path, Map<UuidKey, UuidKey> losing) {
        if (value instanceof IntArrayValue array && array.value().length == 4
                && losing.containsKey(new UuidKey(array.value())))
            throw new Conflict("unsupported-graph-reference",
                    "losing graph UUID occurs at unqualified path " + path, null);
        if (value instanceof ListValue list) {
            for (int index = 0; index < list.values().size(); index++)
                scanUnsupportedReference(list.values().get(index),
                        path + "[" + index + "]", losing);
        }
        if (value instanceof CompoundValue compound) {
            for (Map.Entry<String, Value> entry : compound.values().entrySet())
                scanUnsupportedReference(entry.getValue(), path + "." + entry.getKey(), losing);
        }
    }

    private static CompoundValue schemaTag(RingTrackCompatibilitySchema schema) {
        return compoundOf(
                RingTrackCompatibilityFields.SCHEMA, new IntValue(schema.schemaVersion()),
                RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                        new IntValue(schema.circumferenceBlocks()),
                RingTrackCompatibilityFields.CREATE_VERSION,
                        new StringValue(schema.createVersion()));
    }

    private static CompoundValue compoundOf(Object... entries) {
        if ((entries.length & 1) != 0) throw new IllegalArgumentException("compound entries must be pairs");
        LinkedHashMap<String, Value> values = new LinkedHashMap<>();
        for (int index = 0; index < entries.length; index += 2) {
            values.put((String) entries[index], (Value) entries[index + 1]);
        }
        return new CompoundValue(values);
    }

    private static Value required(CompoundValue compound, String key) {
        Value value = compound.get(key);
        if (value == null) throw new IllegalArgumentException("missing NBT field: " + key);
        return value;
    }

    private static CompoundValue compound(Value value, String description) {
        if (value instanceof CompoundValue compound) return compound;
        throw new IllegalArgumentException(description + " must be an NBT compound");
    }

    private static ListValue list(CompoundValue compound, String key) {
        return list(required(compound, key), key);
    }

    private static ListValue list(Value value, String description) {
        if (value instanceof ListValue list) return list;
        throw new IllegalArgumentException(description + " must be an NBT list");
    }

    private static String string(CompoundValue compound, String key) {
        Value value = required(compound, key);
        if (value instanceof StringValue string) return string.value();
        throw new IllegalArgumentException(key + " must be an NBT string");
    }

    private static int integer(CompoundValue compound, String key) {
        Value value = required(compound, key);
        if (value instanceof IntValue integer) return integer.value();
        throw new IllegalArgumentException(key + " must be an NBT int");
    }

    private static int integer(CompoundValue compound, String key, int defaultValue) {
        return compound.get(key) == null ? defaultValue : integer(compound, key);
    }

    private static int[] intArray(CompoundValue compound, String key, int size) {
        Value value = required(compound, key);
        if (!(value instanceof IntArrayValue array) || array.value().length != size)
            throw new IllegalArgumentException(key + " must be an int[" + size + "]");
        return array.value();
    }

    private static UuidKey uuid(CompoundValue compound, String key) {
        return new UuidKey(intArray(compound, key, 4));
    }

    private record Node(
            CompoundValue tag, CompoundValue location, NodeKey raw, NodeKey canonical) {}

    private record Edge(
            NodeKey from, NodeKey to, int winding, CompoundValue edgeData) {}

    private record EdgeKey(NodeKey from, NodeKey to) {}

    private record Graph(
            UuidKey id,
            CompoundValue tag,
            List<Node> nodes,
            List<Edge> edges,
            CompoundValue points,
            boolean pointsAreEmpty) {}

    private record MergedGraph(
            CompoundValue tag,
            int nodeCount,
            int edgeCount,
            int nonzeroWindings,
            UuidKey survivor,
            List<UuidKey> members) {}

    private static final class Conflict extends RuntimeException {
        private final String code;
        private final Summary summary;
        private Conflict(String code, String message, Summary summary) {
            super(message);
            this.code = code;
            this.summary = summary;
        }
    }

    private static final class UuidKey implements Comparable<UuidKey> {
        private final int[] values;
        private UuidKey(int[] values) {
            if (values.length != 4) throw new IllegalArgumentException("UUID must have four ints");
            this.values = values.clone();
        }
        private IntArrayValue toNbt() { return new IntArrayValue(values); }
        @Override public int compareTo(UuidKey other) {
            for (int index = 0; index < values.length; index++) {
                int compared = Integer.compareUnsigned(values[index], other.values[index]);
                if (compared != 0) return compared;
            }
            return 0;
        }
        @Override public boolean equals(Object other) {
            return other instanceof UuidKey key && Arrays.equals(values, key.values);
        }
        @Override public int hashCode() { return Arrays.hashCode(values); }
        @Override public String toString() { return Arrays.toString(values); }
    }
}
