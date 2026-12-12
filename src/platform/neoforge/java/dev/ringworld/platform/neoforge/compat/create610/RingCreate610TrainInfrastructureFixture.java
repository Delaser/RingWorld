package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.RailwaySavedData;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackEdgeIntersection;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import com.simibubi.create.content.trains.track.TrackPlacement;
import com.simibubi.create.content.trains.track.TrackShape;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Disposable native Create infrastructure probes for the remaining E1C3 matrix. */
public final class RingCreate610TrainInfrastructureFixture {
    private static final int Y = 120;
    private static final int NORMAL_Z = 240;
    private static final int HIGH_Z = 320;
    private static final int LOW_Z = 400;
    private static final Set<ChunkPos> FORCED = new HashSet<>();
    private static final List<BlockPos> OWNERS = new ArrayList<>();
    private static final List<Cell> CELLS = new ArrayList<>();
    private static long intersectionsPreparedAtGameTime = Long.MIN_VALUE;

    private RingCreate610TrainInfrastructureFixture() { }

    public record Snapshot(
            int graphs, int nodes, int directedEdges, int curvedDirectedEdges,
            int intersectionRecords, int physicalIntersections,
            String graphIds, String edgeSignature, String intersectionSignature,
            String durableIntersectionSignature) { }

    public static void prepareIntersections(ServerLevel level) {
        cleanup(level);
        ServerPlayer player = level.players().isEmpty() ? null : level.players().getFirst();
        if (player == null) throw new IllegalStateException("intersection fixture requires a player");
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        buildIntersectionCell(level, player, geometry, 600, NORMAL_Z, false);
        buildIntersectionCell(level, player, geometry,
                geometry.circumferenceBlocks() - 4, HIGH_Z, false);
        buildIntersectionCell(level, player, geometry, 4, LOW_Z, true);
        intersectionsPreparedAtGameTime = level.getGameTime();
    }

    public static Snapshot settledSnapshotOrNull(ServerLevel level) {
        if (intersectionsPreparedAtGameTime == Long.MIN_VALUE
                || level.getGameTime() - intersectionsPreparedAtGameTime < 80L) return null;
        return snapshot(level);
    }

    public static Snapshot snapshot(ServerLevel level) {
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        List<String> graphIds = new ArrayList<>();
        List<String> edges = new ArrayList<>();
        List<String> intersections = new ArrayList<>();
        List<String> stableIntersections = new ArrayList<>();
        Set<TrackNodeLocation> owners = new HashSet<>();
        Set<TrackEdge> edgeIdentities = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<UUID, List<IntersectionRecord>> byIntersection = new HashMap<>();
        int nodeCount = 0;
        int directedCount = 0;
        int curvedCount = 0;
        int intersectionCount = 0;
        for (Map.Entry<UUID, TrackGraph> graphEntry : Create.RAILWAYS.trackNetworks.entrySet()) {
            UUID graphId = graphEntry.getKey();
            TrackGraph graph = graphEntry.getValue();
            RingCreate610TrackGraphAccess graphAccess = (RingCreate610TrackGraphAccess) graph;
            if (!graphAccess.ringworld$trackReady())
                throw new IllegalStateException("intersection graph is pending " + graphId);
            RingCreate610TrackRuntime.schemaFor(level).requireCompatible(
                    graphAccess.ringworld$trackSchemaOrNull());
            graphIds.add(graphId.toString());
            for (TrackNodeLocation location : graph.getNodes()) {
                RingCreate610TrackRuntime.requireCanonical(
                        location, graphAccess.ringworld$trackSchemaOrNull());
                if (!owners.add(location))
                    throw new IllegalStateException("duplicate canonical intersection owner " + location);
                nodeCount++;
                TrackNode from = graph.locateNode(location);
                for (Map.Entry<TrackNode, TrackEdge> connection
                        : graph.getConnectionsFrom(from).entrySet()) {
                    TrackNode to = connection.getKey();
                    TrackEdge edge = connection.getValue();
                    if (!edgeIdentities.add(edge))
                        throw new IllegalStateException("directed intersection edge identity repeats");
                    RingCreate610TrackEdgeAccess edgeAccess = (RingCreate610TrackEdgeAccess) edge;
                    if (!edgeAccess.ringworld$trackReady())
                        throw new IllegalStateException("intersection edge is pending");
                    double length = edge.getLength();
                    if (!Double.isFinite(length) || length <= 0.0 || length >= 96.0)
                        throw new IllegalStateException("non-compact intersection edge " + length);
                    Vec3 start = edge.getPosition(graph, 0.0);
                    Vec3 end = edge.getPosition(graph, 1.0);
                    if (!finite(start) || !finite(end))
                        throw new IllegalStateException("intersection edge image is non-finite");
                    int winding = edgeAccess.ringworld$xWindingLaps();
                    edges.add(graphId + ":" + location(from.getLocation())
                            + "->" + location(to.getLocation())
                            + ":turn=" + edge.isTurn() + ":w=" + winding
                            + ":len=" + length + ":image=" + vector(start) + "->" + vector(end));
                    directedCount++;
                    if (edge.isTurn()) curvedCount++;
                    for (TrackEdgeIntersection intersection : edge.getEdgeData().getIntersections()) {
                        if (!Double.isFinite(intersection.location)
                                || !Double.isFinite(intersection.targetLocation)
                                || intersection.location < 0.0 || intersection.location > length) {
                            throw new IllegalStateException("intersection distance is outside its edge");
                        }
                        IntersectionRecord record = new IntersectionRecord(
                                graphId, from.getLocation(), to.getLocation(), edge.isTurn(),
                                length, intersection.location, intersection.targetLocation,
                                edge.getPosition(graph, intersection.location / length));
                        byIntersection.computeIfAbsent(intersection.id, ignored -> new ArrayList<>())
                                .add(record);
                        intersectionCount++;
                    }
                }
            }
        }
        if (Create.RAILWAYS.trackNetworks.isEmpty())
            throw new IllegalStateException("native intersection fixture created no graphs");
        for (Map.Entry<UUID, List<IntersectionRecord>> entry : byIntersection.entrySet()) {
            List<IntersectionRecord> records = entry.getValue();
            if (records.size() != 4)
                throw new IllegalStateException("intersection " + entry.getKey()
                        + " does not have four directed records: " + records.size());
            boolean straight = records.stream().anyMatch(record -> !record.turn());
            boolean curve = records.stream().anyMatch(IntersectionRecord::turn);
            if (!curve)
                throw new IllegalStateException("intersection has no curved participant");
            for (IntersectionRecord record : records) {
                IntersectionRecord reverse = records.stream().filter(candidate ->
                                candidate.from().equals(record.to())
                                        && candidate.to().equals(record.from()))
                        .findFirst().orElseThrow(() -> new IllegalStateException(
                                "intersection is missing reverse record"));
                if (Math.abs(record.location() + reverse.location() - record.length()) > 1.0e-5)
                    throw new IllegalStateException("forward/reverse distance complement failed");
            }
            List<String> stableRecords = records.stream().map(record ->
                            record.graph() + ":" + location(record.from()) + "->"
                                    + location(record.to()) + ":turn=" + record.turn()
                                    + ":length=" + record.length()
                                    + ":location=" + record.location()
                                    + ":target=" + record.targetLocation())
                    .sorted().toList();
            intersections.add(entry.getKey() + ":records=4:straightCurve=" + straight
                    + ":curveCurve=" + !straight + ":" + stableRecords);
            Vec3 firstPoint = records.getFirst().point();
            double imageXSum = 0.0;
            double ySum = 0.0;
            double zSum = 0.0;
            Set<String> participatingGraphs = new HashSet<>();
            for (IntersectionRecord record : records) {
                if (!finite(record.point()))
                    throw new IllegalStateException("intersection point is non-finite");
                Vec3 imagePoint = new Vec3(
                        geometry.nearestImageX(record.point().x, firstPoint.x),
                        record.point().y, record.point().z);
                if (imagePoint.distanceTo(firstPoint) > 0.1)
                    throw new IllegalStateException("intersection records disagree physically: "
                            + records);
                imageXSum += imagePoint.x;
                ySum += imagePoint.y;
                zSum += imagePoint.z;
                participatingGraphs.add(record.graph().toString());
            }
            List<String> sortedGraphs = participatingGraphs.stream().sorted().toList();
            stableIntersections.add("graphs=" + sortedGraphs
                    + ":straightCurve=" + straight + ":curveCurve=" + !straight
                    + ":point=" + quantized(geometry.wrapX(imageXSum / records.size()))
                    + "/" + quantized(ySum / records.size())
                    + "/" + quantized(zSum / records.size()));
        }
        if (byIntersection.size() < 3)
            throw new IllegalStateException("expected at least three physical intersections, observed "
                    + byIntersection.size());
        graphIds.sort(String::compareTo);
        edges.sort(String::compareTo);
        intersections.sort(String::compareTo);
        stableIntersections.sort(String::compareTo);
        CompoundTag root = RailwaySavedData.load(level.getServer())
                .save(new CompoundTag(), level.registryAccess());
        RingCreate610TrackSchemaNbt.validateFreshRoot(root,
                RingCreate610TrackRuntime.schemaFor(level));
        return new Snapshot(Create.RAILWAYS.trackNetworks.size(), nodeCount, directedCount,
                curvedCount, intersectionCount, byIntersection.size(),
                String.join(",", graphIds), String.join(";", edges),
                String.join(";", intersections), String.join(";", stableIntersections));
    }

    public static void cleanup(ServerLevel level) {
        Set<BlockPos> nativeTrackOwners = new HashSet<>();
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        for (Cell cell : List.copyOf(CELLS))
            collectTrackOwners(level, geometry, cell.centerUnwrappedX(), cell.centerZ(),
                    nativeTrackOwners);
        for (BlockPos owner : nativeTrackOwners)
            level.setBlockAndUpdate(owner, Blocks.AIR.defaultBlockState());
        for (BlockPos owner : List.copyOf(OWNERS))
            level.setBlockAndUpdate(owner, Blocks.AIR.defaultBlockState());
        OWNERS.clear();
        CELLS.clear();
        for (ChunkPos chunk : Set.copyOf(FORCED))
            level.setChunkForced(chunk.x, chunk.z, false);
        FORCED.clear();
        intersectionsPreparedAtGameTime = Long.MIN_VALUE;
    }

    private static void collectTrackOwners(
            ServerLevel level, RingGeometry geometry, int centerUnwrappedX, int centerZ,
            Set<BlockPos> owners) {
        for (int dx = -32; dx <= 32; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                BlockPos owner = canonical(geometry,
                        new BlockPos(centerUnwrappedX + dx, Y, centerZ + dz));
                if (level.getBlockState(owner).getBlock() instanceof TrackBlock)
                    owners.add(owner);
            }
        }
    }

    private static void buildIntersectionCell(
            ServerLevel level, ServerPlayer player, RingGeometry geometry,
            int centerUnwrappedX, int centerZ, boolean reverse) {
        CELLS.add(new Cell(centerUnwrappedX, centerZ));
        BlockState xTrack = track().setValue(TrackBlock.SHAPE, TrackShape.XO);
        BlockState zTrack = track().setValue(TrackBlock.SHAPE, TrackShape.ZO);
        for (int dx = -20; dx <= 20; dx++)
            place(level, geometry, new BlockPos(centerUnwrappedX + dx, Y, centerZ), xTrack);
        BlockPos a1 = canonical(geometry,
                new BlockPos(centerUnwrappedX - 7, Y, centerZ - 6));
        BlockPos a2 = canonical(geometry,
                new BlockPos(centerUnwrappedX + 7, Y, centerZ + 6));
        BlockPos b1 = canonical(geometry,
                new BlockPos(centerUnwrappedX - 7, Y, centerZ + 6));
        BlockPos b2 = canonical(geometry,
                new BlockPos(centerUnwrappedX + 7, Y, centerZ - 6));
        place(level, geometry, a1, xTrack);
        place(level, geometry, a2, zTrack);
        place(level, geometry, b1, xTrack);
        place(level, geometry, b2, zTrack);
        if (reverse) {
            connect(level, player, a2, a1);
            connect(level, player, b2, b1);
        } else {
            connect(level, player, a1, a2);
            connect(level, player, b1, b2);
        }
    }

    private static void connect(
            ServerLevel level, ServerPlayer player, BlockPos first, BlockPos second) {
        ItemStack tracks = new ItemStack(BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath("create", "track")), 64);
        if (!TrackBlockItem.select(level, first, new Vec3(1.0, 0.0, 0.0), tracks))
            throw new IllegalStateException("native track first selection failed " + first);
        TrackPlacement.ConnectingFrom selected =
                tracks.get(AllDataComponents.TRACK_CONNECTING_FROM);
        if (selected == null || !selected.pos().equals(first))
            throw new IllegalStateException("native track selection component is missing");
        float priorYaw = player.getYRot();
        float priorPitch = player.getXRot();
        player.setYRot(0.0F);
        player.setXRot(0.0F);
        try {
            TrackPlacement.tryConnect(level, player, second, level.getBlockState(second),
                    tracks, false, false);
        } finally {
            player.setYRot(priorYaw);
            player.setXRot(priorPitch);
        }
        // Native placement can extend each endpoint before installing the two
        // TrackBlockEntities. The graph/TBE snapshot below validates the actual
        // native owners rather than assuming the originally clicked blocks.
    }

    private static void place(
            ServerLevel level, RingGeometry geometry, BlockPos source, BlockState state) {
        BlockPos owner = canonical(geometry, source);
        if (!OWNERS.add(owner)) return;
        ChunkPos chunk = new ChunkPos(owner);
        if (FORCED.add(chunk)) level.setChunkForced(chunk.x, chunk.z, true);
        level.setBlockAndUpdate(owner.below(), Blocks.WHITE_CONCRETE.defaultBlockState());
        level.setBlockAndUpdate(owner, state);
    }

    private static BlockState track() {
        return BuiltInRegistries.BLOCK.get(
                ResourceLocation.fromNamespaceAndPath("create", "track")).defaultBlockState();
    }

    private static BlockPos canonical(RingGeometry geometry, BlockPos source) {
        int x = geometry.wrapBlockX(source.getX());
        return x == source.getX() ? source
                : new BlockPos(x, source.getY(), source.getZ());
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private static String vector(Vec3 value) {
        return value.x + "/" + value.y + "/" + value.z;
    }

    private static String location(TrackNodeLocation value) {
        return vector(value.getLocation());
    }

    private static double quantized(double value) {
        // Native Create recomputes intersection UUIDs and sampled locations on
        // load. Its physical crossing tolerance is coarser than this 1/20-block
        // durable comparison, while graph/edge identity remains exact above.
        return Math.rint(value * 20.0) / 20.0;
    }

    private record IntersectionRecord(
            UUID graph, TrackNodeLocation from, TrackNodeLocation to, boolean turn,
            double length, double location, double targetLocation, Vec3 point) { }

    private record Cell(int centerUnwrappedX, int centerZ) { }
}
