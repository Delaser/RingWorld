package dev.ringworld.compat.create608;

import dev.ringworld.server.RingNether;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import dev.ringworld.compat.create608.RingCreate608ClientLevelIdentity;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import dev.ringworld.world.RingTrackCoordinates;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/** Scoped ownership and construction state for the exact Create 6.0.8 graph adapter. */
public final class RingCreate608TrackRuntime {
    public static final int PACKET_MAGIC = 0x52575447; // RWTG

    private static final ThreadLocal<GraphContext> ACTIVE_GRAPH = new ThreadLocal<>();
    private static final ThreadLocal<EdgeQueue> ACTIVE_EDGES = new ThreadLocal<>();

    private RingCreate608TrackRuntime() { }

    public record GraphContext(RingTrackCompatibilitySchema schema, boolean ready) {
        public GraphContext {
            Objects.requireNonNull(schema, "schema");
        }
    }

    private record EdgeConstruction(
            int fromNetId, int toNetId, int winding, RingTrackCompatibilitySchema schema,
            boolean ready) { }

    private static final class EdgeQueue {
        private final Deque<EdgeConstruction> remaining;

        private EdgeQueue(List<EdgeConstruction> entries) {
            remaining = new ArrayDeque<>(entries);
        }
    }

    public static RingTrackCompatibilitySchema schemaFor(ServerLevel level) {
        RingGeometry geometry = RingWorldServer.geometryFor(level.getServer().overworld());
        return new RingTrackCompatibilitySchema(
                RingTrackCompatibilitySchema.CURRENT_SCHEMA_VERSION,
                geometry.circumferenceBlocks(), RingTrackCompatibilitySchema.CREATE_6_0_8);
    }

    public static RingGeometry geometryFor(Level level) {
        if (level == null || !RingNether.periodic(level.dimension())) return null;
        if (level instanceof ServerLevel serverLevel)
            return RingWorldServer.geometryFor(serverLevel);
        if (!level.isClientSide()) return null;
        if (level.dimension() == Level.NETHER) return RingNether.forGraph();
        return RingCreate608ClientLevelIdentity.geometry();
    }

    public static <T> T withServerGraphContext(LevelAccessor level, Supplier<T> action) {
        if (!(level instanceof ServerLevel serverLevel)) return action.get();
        return withGraphContext(schemaFor(serverLevel), true, action);
    }

    public static void withServerGraphContext(LevelAccessor level, Runnable action) {
        withServerGraphContext(level, () -> {
            action.run();
            return null;
        });
    }

    public static <T> T withGraphContext(
            RingTrackCompatibilitySchema schema, boolean ready, Supplier<T> action) {
        GraphContext previous = ACTIVE_GRAPH.get();
        GraphContext next = new GraphContext(schema, ready);
        if (previous != null) previous.schema().requireCompatible(schema);
        ACTIVE_GRAPH.set(next);
        try {
            return action.get();
        } finally {
            if (previous == null) ACTIVE_GRAPH.remove();
            else ACTIVE_GRAPH.set(previous);
        }
    }

    public static GraphContext activeGraphContextOrNull() {
        return ACTIVE_GRAPH.get();
    }

    public static TrackNodeLocation canonicalLocation(
            TrackNodeLocation location, RingTrackCompatibilitySchema schema) {
        if (location == null || !RingNether.periodic(location.dimension)) return location;
        RingTrackCoordinates.NodeKey canonicalKey = RingTrackCoordinates.canonical(
                nodeKey(location), schema.circumferenceHalfBlocks());
        int zHalf = location.dimension == Level.NETHER
                ? Math.floorMod(location.getZ(), 2 * RingNether.forGraph().widthBlocks()) : location.getZ();
        if (canonicalKey.xHalf() == location.getX() && zHalf == location.getZ()) return location;
        TrackNodeLocation canonical = new TrackNodeLocation(
                canonicalKey.xHalf() / 2.0, location.getY() / 2.0, zHalf / 2.0)
                .in(location.dimension);
        canonical.yOffsetPixels = location.yOffsetPixels;
        return canonical;
    }

    public static void requireCanonical(
            TrackNodeLocation location, RingTrackCompatibilitySchema schema) {
        if (!RingNether.periodic(location.dimension)) return;
        if (location.dimension == Level.NETHER
                && (location.getZ() < 0 || location.getZ() >= 2 * RingNether.forGraph().widthBlocks()))
            throw new IllegalStateException("non-canonical Nether track Z2=" + location.getZ());
        int x = location.getX();
        if (x < 0 || x >= schema.circumferenceHalfBlocks()) {
            throw new IllegalStateException(
                    "non-canonical Create track owner X2=" + x
                            + " for circumference2=" + schema.circumferenceHalfBlocks());
        }
    }

    public static <T> T withConnectedEdgeConstruction(
            TrackNode rawFrom, TrackNode rawTo,
            TrackNodeLocation rawFromLocation, TrackNodeLocation rawToLocation,
            RingTrackCompatibilitySchema schema, boolean ready, Supplier<T> action) {
        int winding = winding(rawFromLocation, rawToLocation, schema);
        List<EdgeConstruction> entries = List.of(
                new EdgeConstruction(rawFrom.getNetId(), rawTo.getNetId(), winding, schema, ready),
                new EdgeConstruction(rawTo.getNetId(), rawFrom.getNetId(),
                        Math.negateExact(winding), schema, ready));
        return withEdgeQueue(entries, action);
    }

    public static <T> T withPacketEdgeConstruction(
            RingTrackCompatibilitySchema schema, boolean ready,
            List<RingCreate608TrackPacketAccess.DirectedEdgeWire> wires,
            Supplier<T> action) {
        List<EdgeConstruction> entries = new ArrayList<>(wires.size());
        for (var wire : wires) {
            entries.add(new EdgeConstruction(
                    wire.fromNetId(), wire.toNetId(), wire.xWindingLaps(), schema, ready));
        }
        return withEdgeQueue(entries, action);
    }

    public static <T> T withReadEdgeConstruction(
            TrackNode from, TrackNode to, RingTrackCompatibilitySchema schema,
            int winding, boolean ready, Supplier<T> action) {
        return withEdgeQueue(List.of(new EdgeConstruction(
                from.getNetId(), to.getNetId(), winding, schema, ready)), action);
    }

    private static <T> T withEdgeQueue(List<EdgeConstruction> entries, Supplier<T> action) {
        EdgeQueue previous = ACTIVE_EDGES.get();
        if (previous != null) throw new IllegalStateException("nested Create edge construction");
        EdgeQueue queue = new EdgeQueue(entries);
        ACTIVE_EDGES.set(queue);
        try {
            T result = action.get();
            if (!queue.remaining.isEmpty()) {
                throw new IllegalStateException(
                        "Create edge construction consumed "
                                + (entries.size() - queue.remaining.size()) + "/" + entries.size()
                                + " directed windings");
            }
            return result;
        } finally {
            ACTIVE_EDGES.remove();
        }
    }

    public static void initializeConstructedEdge(TrackEdge edge) {
        EdgeQueue queue = ACTIVE_EDGES.get();
        if (queue == null) return;
        EdgeConstruction construction = queue.remaining.pollFirst();
        if (construction == null) {
            throw new IllegalStateException("Create constructed more directed edges than declared");
        }
        if (edge.node1.getNetId() != construction.fromNetId()
                || edge.node2.getNetId() != construction.toNetId()) {
            throw new IllegalStateException(
                    "Create directed-edge order mismatch: expected "
                            + construction.fromNetId() + "->" + construction.toNetId()
                            + ", observed " + edge.node1.getNetId() + "->" + edge.node2.getNetId());
        }
        ((RingCreate608TrackEdgeAccess) edge).ringworld$initializeTrackEdge(
                construction.schema(), construction.winding(), construction.ready());
    }

    public static int winding(
            TrackNodeLocation rawFrom, TrackNodeLocation rawTo,
            RingTrackCompatibilitySchema schema) {
        if (!RingNether.periodic(rawFrom.dimension) || !RingNether.periodic(rawTo.dimension)) return 0;
        if (!Objects.equals(rawFrom.dimension, rawTo.dimension)) return 0;
        var from = nodeKey(rawFrom);
        var to = nodeKey(rawTo);
        return RingTrackCoordinates.canonicalEdge(
                from, to, schema.circumferenceHalfBlocks()).xWindingLaps();
    }

    private static RingTrackCoordinates.NodeKey nodeKey(TrackNodeLocation location) {
        return new RingTrackCoordinates.NodeKey(
                location.getX(), location.getY(), location.getZ(),
                location.dimension.location().toString(), location.yOffsetPixels);
    }

    public static Vec3 periodicEnd(TrackEdge edge, RingTrackCompatibilitySchema schema, int winding) {
        Vec3 nativeEnd = edge.node2.getLocation().getLocation();
        double z = nativeEnd.z;
        if (edge.node1.getLocation().dimension == Level.NETHER && RingNether.forGraph() != null) {
            double start = edge.node1.getLocation().getLocation().z;
            z = RingNether.forGraph().nearestImageZ(z, start);
        }
        return new Vec3(nativeEnd.x + (double) winding * schema.circumferenceBlocks(), nativeEnd.y, z);
    }

    public static double nearestPeriodicX(
            double value, double reference, RingTrackCompatibilitySchema schema) {
        if (!Double.isFinite(value) || !Double.isFinite(reference))
            throw new IllegalStateException("non-finite Create periodic coordinate");
        double result = dev.ringworld.world.RingPeriodicCoordinates.nearestX(
                value, reference, schema.circumferenceBlocks());
        if (!Double.isFinite(result))
            throw new IllegalStateException("Create periodic coordinate overflow");
        return result;
    }
}
