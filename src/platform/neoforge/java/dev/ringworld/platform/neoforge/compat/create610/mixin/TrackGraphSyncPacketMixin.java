package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphSyncPacket;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.BezierConnection;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610BezierCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackEdgeAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketCodec;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketEdgeCaptures;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketEdgeCaptures.NativeEntry;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketEdgeCaptures.Projection;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Endpoint;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.FrozenEdge;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.ResolvedWinding;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Snapshot;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackGraphSyncPacket.class, remap = false)
public abstract class TrackGraphSyncPacketMixin implements RingCreate610TrackPacketAccess {
    @Shadow List<?> addedEdges;
    @Shadow Map<Integer, ?> addedNodes;
    @Shadow Map<Integer, ?> splitSubGraphs;
    @Shadow boolean fullWipe;

    @Unique private RingTrackCompatibilitySchema ringworld$packetSchema;
    @Unique private List<DirectedEdgeWire> ringworld$packetEdges = List.of();
    @Unique private Snapshot ringworld$frozenPacket;
    @Unique private final Object ringworld$packetOwnerToken = new Object();
    @Unique private final RingCreate610TrackPacketEdgeCaptures ringworld$incrementalCaptures =
            new RingCreate610TrackPacketEdgeCaptures();
    @Unique private static final Map<Class<?>, Method> ringworld$firstMethods =
            new ConcurrentHashMap<>();
    @Unique private static final Map<Class<?>, Method> ringworld$secondMethods =
            new ConcurrentHashMap<>();

    @Inject(method = "<init>(Ljava/util/UUID;I)V", at = @At("RETURN"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$capturePacketSchema(UUID graphId, int netId, CallbackInfo ci) {
        TrackGraph graph = Create.RAILWAYS.trackNetworks.get(graphId);
        if (graph != null) {
            RingCreate610TrackGraphAccess access = (RingCreate610TrackGraphAccess) graph;
            ringworld$packetSchema = access.ringworld$trackSchemaOrNull();
            if (ringworld$packetSchema == null || !access.ringworld$trackReady())
                throw new IllegalStateException(
                        "Create graph packet owner is not RingWorld-ready: " + graphId);
            return;
        }
        var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
        if (context == null || !context.ready())
            throw new IllegalStateException("Create graph packet has no validated owner: " + graphId);
        // Native graphRemoved creates its zero-edge delete packet after the
        // graph has left the manager map, but still inside the scoped owning
        // TrackPropagator call. Carry the same immutable schema atomically.
        ringworld$packetSchema = context.schema();
    }

    @Inject(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("RETURN"),
            require = 2, expect = 2, allow = 2)
    private void ringworld$readPacketSchema(FriendlyByteBuf buffer, CallbackInfo ci) {
        int magic = buffer.readInt();
        if (magic != RingCreate610TrackRuntime.PACKET_MAGIC)
            throw new IllegalStateException("RingWorld/Create graph packet magic mismatch");
        try {
            ringworld$packetSchema = new RingTrackCompatibilitySchema(
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf(32));
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("RingWorld/Create graph packet schema mismatch", exception);
        }
        ringworld$packetEdges = RingCreate610TrackPacketCodec.read(
                buffer, addedEdges == null ? 0 : addedEdges.size());
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        ringworld$frozenPacket = new Snapshot(
                System.identityHashCode(packet), packet.graphId, packet.netId,
                ringworld$packetOwnerToken, 0,
                fullWipe, packet.packetDeletesGraph, ringworld$packetSchema,
                ringworld$packetEdges.stream()
                        .map(edge -> new FrozenEdge(
                                edge.fromNetId(), edge.toNetId(), edge.xWindingLaps(),
                                ringworld$packetOwnerToken, 0))
                        .toList());
        ringworld$validatePacketShape();
    }

    @Inject(method = "write(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("RETURN"),
            require = 2, expect = 2, allow = 2)
    private void ringworld$writePacketSchema(FriendlyByteBuf buffer, CallbackInfo ci) {
        if (ringworld$packetSchema == null)
            throw new IllegalStateException("Create graph packet has no RingWorld schema");
        if (ringworld$frozenPacket == null)
            throw new IllegalStateException(
                    "Create graph packet was not finalized before Netty encode");
        ringworld$packetSchema.requireCompatible(ringworld$frozenPacket.schema());
        ringworld$validatePacketShape();
        buffer.writeInt(RingCreate610TrackRuntime.PACKET_MAGIC);
        buffer.writeVarInt(ringworld$packetSchema.schemaVersion());
        buffer.writeVarInt(ringworld$packetSchema.circumferenceBlocks());
        buffer.writeUtf(ringworld$packetSchema.createVersion(), 32);
        RingCreate610TrackPacketCodec.write(buffer, ringworld$packetEdges);
    }

    @Override
    public RingTrackCompatibilitySchema ringworld$packetTrackSchema() {
        if (ringworld$packetSchema == null)
            throw new IllegalStateException("Create graph packet schema is unavailable");
        return ringworld$packetSchema;
    }

    @Override
    public List<DirectedEdgeWire> ringworld$packetDirectedEdges() {
        return ringworld$packetEdges;
    }

    @Override
    public void ringworld$freezeDirectedEdges(TrackGraph exactOwnerOrNull) {
        Snapshot candidate = ringworld$captureDirectedEdges(exactOwnerOrNull);
        ringworld$frozenPacket = RingCreate610TrackPacketFreezeState.freeze(
                ringworld$frozenPacket, candidate);
        ringworld$packetEdges = ringworld$frozenPacket.edges().stream()
                .map(edge -> new DirectedEdgeWire(
                        edge.fromNetId(), edge.toNetId(), edge.winding()))
                .toList();
        ringworld$validatePacketShape();
    }

    @Override
    public void ringworld$captureIncrementalDirectedEdge(
            Object encodedEntry, TrackGraph graph, TrackNode from, TrackNode to, TrackEdge edge) {
        if (ringworld$packetSchema == null)
            throw new IllegalStateException("Create graph packet schema is unavailable");
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        RingCreate610TrackGraphAccess graphAccess = (RingCreate610TrackGraphAccess) graph;
        RingCreate610TrackEdgeAccess edgeAccess = (RingCreate610TrackEdgeAccess) edge;
        if (!packet.graphId.equals(graph.id)
                || packet.netId != graphAccess.ringworld$nativeNetId()) {
            throw new IllegalStateException(
                    "Create incremental edge capture owner identity mismatch: " + graph.id);
        }
        if (!graphAccess.ringworld$trackReady() || !edgeAccess.ringworld$trackReady())
            throw new IllegalStateException(
                    "Create incremental edge capture owner or edge is pending");
        ringworld$packetSchema.requireCompatible(graphAccess.ringworld$trackSchemaOrNull());
        ringworld$packetSchema.requireCompatible(edgeAccess.ringworld$trackSchemaOrNull());
        if (graph.getNode(from.getNetId()) != from || graph.getNode(to.getNetId()) != to
                || graph.getConnectionsFrom(from).get(to) != edge) {
            throw new IllegalStateException(
                    "Create incremental edge capture does not match its authoritative owner");
        }
        ringworld$incrementalCaptures.capture(
                encodedEntry, new Endpoint(from.getNetId(), to.getNetId()),
                edgeAccess.ringworld$xWindingLaps(), ringworld$packetSchema,
                graphAccess.ringworld$trackGenerationToken(),
                edgeAccess.ringworld$trackGenerationToken(),
                System.identityHashCode(graph), System.identityHashCode(edge));
    }

    @Override
    public void ringworld$freezeCapturedDirectedEdges() {
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        Projection projection = ringworld$incrementalCaptures.project(
                ringworld$packetSchema, ringworld$nativeEntryOrder());
        List<FrozenEdge> frozenEdges = projection.edges();
        Object ownerToken = projection.ownerToken() == null
                ? ringworld$packetOwnerToken : projection.ownerToken();
        Snapshot candidate = new Snapshot(
                System.identityHashCode(packet), packet.graphId, packet.netId,
                ownerToken, projection.ownerIdentity(),
                fullWipe, packet.packetDeletesGraph, ringworld$packetSchema, frozenEdges);
        ringworld$frozenPacket = RingCreate610TrackPacketFreezeState.freeze(
                ringworld$frozenPacket, candidate);
        ringworld$packetEdges = frozenEdges.stream()
                .map(edge -> new DirectedEdgeWire(
                        edge.fromNetId(), edge.toNetId(), edge.winding()))
                .toList();
        ringworld$validatePacketShape();
    }

    @Override
    public Snapshot ringworld$packetFreezeSnapshotOrNull() {
        return ringworld$frozenPacket;
    }

    @Override
    public boolean ringworld$packetFullWipe() {
        return fullWipe;
    }

    @Override
    public boolean ringworld$packetDeletesGraph() {
        return ((TrackGraphSyncPacket) (Object) this).packetDeletesGraph;
    }

    @Override
    public void ringworld$validatePacketShape() {
        if (ringworld$packetSchema == null)
            throw new IllegalStateException("Create graph packet schema is unavailable");
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        // Create's native codec returns immediately for a graph-delete packet.
        // Its retained mutable lists therefore are not part of the wire shape.
        List<?> nativeEdges = packet.packetDeletesGraph || addedEdges == null
                ? List.of() : addedEdges;
        List<Endpoint> nativeOrder = ringworld$nativeEndpointOrder();
        RingCreate610TrackPacketFreezeState.validatePacketShape(
                ringworld$frozenPacket, System.identityHashCode(this),
                packet.graphId, packet.netId, fullWipe, packet.packetDeletesGraph,
                nativeOrder);
        if (nativeEdges.size() != ringworld$packetEdges.size())
            throw new IllegalStateException("Create graph packet frozen winding shape mismatch");
        for (int index = 0; index < nativeEdges.size(); index++) {
            Object edge = addedEdges.get(index);
            Object nativeCurve = ringworld$second(edge);
            if (nativeCurve != null && !(nativeCurve instanceof BezierConnection curve))
                throw new IllegalStateException("Create graph packet curve has an unexpected type");
            if (nativeCurve instanceof BezierConnection curve
                    && (!Double.isFinite(curve.getLength()) || curve.getLength() <= 0.0))
                throw new IllegalStateException("Create graph packet curve is malformed");
            Object nodes = ringworld$first(ringworld$first(edge));
            DirectedEdgeWire wire = ringworld$packetEdges.get(index);
            if (ringworld$integer(ringworld$first(nodes)) != wire.fromNetId()
                    || ringworld$integer(ringworld$second(nodes)) != wire.toNetId()) {
                throw new IllegalStateException(
                        "Create graph packet winding order mismatch at directed edge " + index);
            }
        }
    }

    @Override
    public void ringworld$validatePacketAgainstExistingGraph(TrackGraph existingGraph) {
        ringworld$validatePacketShape();
        for (int index = 0; index < ringworld$packetEdges.size(); index++) {
            DirectedEdgeWire wire = ringworld$packetEdges.get(index);
            boolean fromPresent = addedNodes != null && addedNodes.containsKey(wire.fromNetId());
            boolean toPresent = addedNodes != null && addedNodes.containsKey(wire.toNetId());
            if (!fullWipe && existingGraph != null) {
                fromPresent |= existingGraph.getNode(wire.fromNetId()) != null;
                toPresent |= existingGraph.getNode(wire.toNetId()) != null;
            }
            if (!fromPresent || !toPresent)
                throw new IllegalStateException(
                        "Create graph packet directed edge references a missing endpoint before apply");
            Object curveValue = ringworld$second(addedEdges.get(index));
            if (curveValue instanceof BezierConnection curve) {
                TrackNode from = ringworld$packetNode(existingGraph, wire.fromNetId());
                TrackNode to = ringworld$packetNode(existingGraph, wire.toNetId());
                RingCreate610BezierCoordinates.validateDirected(
                        curve, from.getLocation().getLocation().x,
                        to.getLocation().getLocation().x,
                        ringworld$packetSchema, wire.xWindingLaps());
            }
        }
    }

    @Unique
    private TrackNode ringworld$packetNode(TrackGraph existingGraph, int netId) {
        Object encoded = addedNodes == null ? null : addedNodes.get(netId);
        if (encoded != null) {
            Object location = ringworld$first(encoded);
            Object normal = ringworld$second(encoded);
            if (!(location instanceof TrackNodeLocation nodeLocation)
                    || !(normal instanceof Vec3 nodeNormal))
                throw new IllegalStateException("Create graph packet node has an unexpected shape");
            return new TrackNode(nodeLocation, netId, nodeNormal);
        }
        TrackNode existing = existingGraph == null ? null : existingGraph.getNode(netId);
        if (existing == null)
            throw new IllegalStateException("Create graph packet curve endpoint is unavailable");
        return existing;
    }

    @Unique
    private Snapshot ringworld$captureDirectedEdges(TrackGraph graph) {
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        List<Endpoint> nativeOrder = ringworld$nativeEndpointOrder();
        if (ringworld$packetSchema == null)
            throw new IllegalStateException("Create graph packet schema is unavailable");
        if (nativeOrder.isEmpty()) {
            return RingCreate610TrackPacketFreezeState.capture(
                    System.identityHashCode(packet), packet.graphId, packet.netId,
                    ringworld$packetOwnerToken, 0,
                    fullWipe, packet.packetDeletesGraph, ringworld$packetSchema,
                    nativeOrder, endpoint -> {
                        throw new AssertionError("zero-edge packet resolved an edge");
                    });
        }
        if (graph == null)
            throw new IllegalStateException(
                    "nonempty Create graph packet has no finalization owner: " + packet.graphId);
        RingCreate610TrackGraphAccess graphAccess = (RingCreate610TrackGraphAccess) graph;
        if (!packet.graphId.equals(graph.id)
                || packet.netId != graphAccess.ringworld$nativeNetId()) {
            throw new IllegalStateException(
                    "Create graph packet finalization owner identity mismatch: " + packet.graphId);
        }
        if (!graphAccess.ringworld$trackReady())
            throw new IllegalStateException(
                    "Create graph packet finalization owner is pending: " + packet.graphId);
        ringworld$packetSchema.requireCompatible(graphAccess.ringworld$trackSchemaOrNull());
        List<TrackGraph> authoritativeGraphs = ringworld$authoritativeGraphs(graph);
        return RingCreate610TrackPacketFreezeState.capture(
                System.identityHashCode(packet), packet.graphId, packet.netId,
                graphAccess.ringworld$trackGenerationToken(), System.identityHashCode(graph),
                fullWipe, packet.packetDeletesGraph,
                ringworld$packetSchema, nativeOrder,
                endpoint -> ringworld$resolveAuthoritativeWinding(
                        authoritativeGraphs, endpoint));
    }

    @Unique
    private List<TrackGraph> ringworld$authoritativeGraphs(TrackGraph primary) {
        List<TrackGraph> graphs = new ArrayList<>();
        graphs.add(primary);
        if (splitSubGraphs == null || splitSubGraphs.isEmpty()) return List.copyOf(graphs);
        for (Object encoded : splitSubGraphs.values()) {
            int expectedNetId = ringworld$integer(ringworld$first(encoded));
            Object rawId = ringworld$second(encoded);
            if (!(rawId instanceof UUID graphId))
                throw new IllegalStateException(
                        "Create graph packet split owner UUID has an unexpected shape");
            TrackGraph split = Create.RAILWAYS.trackNetworks.get(graphId);
            if (split == null)
                throw new IllegalStateException(
                        "Create graph packet split owner is absent at finalization: " + graphId);
            RingCreate610TrackGraphAccess access = (RingCreate610TrackGraphAccess) split;
            if (access.ringworld$nativeNetId() != expectedNetId)
                throw new IllegalStateException(
                        "Create graph packet split owner net id changed at finalization: " + graphId);
            if (!access.ringworld$trackReady())
                throw new IllegalStateException(
                        "Create graph packet split owner is pending at finalization: " + graphId);
            ringworld$packetSchema.requireCompatible(access.ringworld$trackSchemaOrNull());
            if (graphs.stream().noneMatch(candidate -> candidate == split)) graphs.add(split);
        }
        return List.copyOf(graphs);
    }

    @Unique
    private List<Endpoint> ringworld$nativeEndpointOrder() {
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        if (packet.packetDeletesGraph || addedEdges == null || addedEdges.isEmpty())
            return List.of();
        List<Endpoint> endpoints = new ArrayList<>(addedEdges.size());
        for (Object encoded : addedEdges) {
            Object ids = ringworld$first(ringworld$first(encoded));
            int fromId = ringworld$integer(ringworld$first(ids));
            int toId = ringworld$integer(ringworld$second(ids));
            endpoints.add(new Endpoint(fromId, toId));
        }
        return List.copyOf(endpoints);
    }

    @Unique
    private List<NativeEntry> ringworld$nativeEntryOrder() {
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) this;
        if (packet.packetDeletesGraph || addedEdges == null || addedEdges.isEmpty())
            return List.of();
        List<NativeEntry> entries = new ArrayList<>(addedEdges.size());
        for (Object encoded : addedEdges) {
            Object ids = ringworld$first(ringworld$first(encoded));
            Endpoint endpoint = new Endpoint(
                    ringworld$integer(ringworld$first(ids)),
                    ringworld$integer(ringworld$second(ids)));
            entries.add(new NativeEntry(encoded, endpoint));
        }
        return List.copyOf(entries);
    }

    @Unique
    private ResolvedWinding ringworld$resolveAuthoritativeWinding(
            List<TrackGraph> graphs, Endpoint endpoint) {
        ResolvedWinding resolved = null;
        for (TrackGraph graph : graphs) {
            TrackNode from = graph.getNode(endpoint.fromNetId());
            TrackNode to = graph.getNode(endpoint.toNetId());
            if (from == null || to == null) continue;
            TrackEdge edge = graph.getConnectionsFrom(from).get(to);
            TrackEdge reciprocal = graph.getConnectionsFrom(to).get(from);
            if (edge == null || reciprocal == null) continue;
            if (resolved != null)
                throw new IllegalStateException(
                        "Create graph packet edge has multiple authoritative split owners: "
                                + endpoint);
            RingCreate610TrackEdgeAccess access = (RingCreate610TrackEdgeAccess) edge;
            RingCreate610TrackEdgeAccess reverse = (RingCreate610TrackEdgeAccess) reciprocal;
            ringworld$packetSchema.requireCompatible(access.ringworld$trackSchemaOrNull());
            ringworld$packetSchema.requireCompatible(reverse.ringworld$trackSchemaOrNull());
            if (!access.ringworld$trackReady() || !reverse.ringworld$trackReady())
                throw new IllegalStateException(
                        "Create graph packet edge is pending at finalization");
            resolved = new ResolvedWinding(
                    access.ringworld$xWindingLaps(), reverse.ringworld$xWindingLaps(),
                    ((RingCreate610TrackGraphAccess) graph).ringworld$trackGenerationToken(),
                    access.ringworld$trackGenerationToken(),
                    System.identityHashCode(graph), System.identityHashCode(edge));
        }
        if (resolved == null)
            throw new IllegalStateException(
                    "Create graph packet references a missing authoritative node: edge="
                            + endpoint.fromNetId() + "->" + endpoint.toNetId()
                            + ", graphCandidates=" + graphs.stream()
                                    .map(graph -> graph.id + "@" + System.identityHashCode(graph)
                                            + graph.getNodes().stream().limit(32).toList())
                                    .toList()
                            + ", packetEdges=" + ringworld$nativeEndpointOrder());
        return resolved;
    }

    @Unique
    private static Object ringworld$first(Object pair) {
        return ringworld$invoke(pair, "getFirst", ringworld$firstMethods);
    }

    @Unique
    private static Object ringworld$second(Object pair) {
        return ringworld$invoke(pair, "getSecond", ringworld$secondMethods);
    }

    @Unique
    private static Object ringworld$invoke(
            Object owner, String methodName, Map<Class<?>, Method> cache) {
        if (owner == null) throw new IllegalStateException("Create graph packet pair is null");
        try {
            Method method = cache.computeIfAbsent(owner.getClass(), type -> {
                try {
                    return type.getMethod(methodName);
                } catch (NoSuchMethodException exception) {
                    throw new IllegalStateException(
                            "Qualified Create packet pair ABI is missing " + methodName, exception);
                }
            });
            return method.invoke(owner);
        } catch (IllegalAccessException | InvocationTargetException exception) {
            throw new IllegalStateException(
                    "Qualified Create packet pair ABI invocation failed: " + methodName, exception);
        }
    }

    @Unique
    private static int ringworld$integer(Object value) {
        if (!(value instanceof Integer integer))
            throw new IllegalStateException("Create graph packet node id is not an integer");
        return integer;
    }
}
