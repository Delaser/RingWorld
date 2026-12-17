package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.Create;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.RailwaySavedData;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphBounds;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.signal.SingleBlockEntityEdgePoint;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackPlacement;
import com.simibubi.create.content.trains.track.TrackShape;
import dev.ringworld.RingWorldMod;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilityFields;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;

/** Disposable native TrackBlock/TrackPropagator proof for fresh E1C2 worlds. */
public final class RingCreate610TrainGraphFixture {
    private static final String PROPERTY = "ringworld.createCompatTrainGraph";
    private static final String PHASE_PROPERTY = "ringworld.createCompatTrainGraphPhase";
    private static final Path REOPEN_EVIDENCE = Path.of("train-graph-c2-reopen-owner.txt");
    private static final int Y = 120;
    private static final int Z = 72;

    private static int ticks;
    private static boolean placed;
    private static boolean complete;
    private static boolean failed;
    private static List<BlockPos> positions = List.of();
    private static BlockState trackState;

    private RingCreate610TrainGraphFixture() { }

    public record ClientProbeSnapshot(
            java.util.UUID graphId, int nodes, int directedEdges, int nonzeroWindings,
            String identity) { }

    public record CurveProbeSnapshot(
            java.util.UUID graphId, int nodes, int directedEdges, int curvedDirectedEdges,
            int positiveWindings, int negativeWindings, int canonicalConnections,
            String directedLengths, String connectionOwners) { }

    public record CurvePointSnapshot(
            CurveProbeSnapshot graph, int edgePointReferences) { }

    public record CurvePointInventory(
            int stations, int signals, int observers, String points) { }

    public static void tick(MinecraftServer server) {
        String mode = System.getProperty(PROPERTY);
        if (mode == null || complete || failed || server.overworld() == null) return;
        try {
            ServerLevel level = server.overworld();
            ++ticks;
            if (ticks == 10) {
                positions = positions(level, mode);
                for (ChunkPos chunk : chunks(positions))
                    level.setChunkForced(chunk.x, chunk.z, true);
                return;
            }
            if (ticks == 25) {
                trackState = BuiltInRegistries.BLOCK.get(
                                ResourceLocation.fromNamespaceAndPath("create", "track"))
                        .defaultBlockState()
                        .setValue(TrackBlock.SHAPE, TrackShape.XO);
                if ("reopen".equals(phase())) verifySourceBlocks(level, true);
                else place(level, positions, trackState);
                placed = true;
                return;
            }
            if (!placed) return;
            if (ticks == 55) {
                verify(level, mode, 1, true);
                if ("reopen".equals(phase())) requireReopenIdentity(level, mode);
                if ("arm".equals(phase())) {
                    persistReopenIdentity(level, mode);
                    verifySerializedRoot(server, level);
                    complete = true;
                    RingWorldMod.LOGGER.info(
                            "[create-train-graph-c2] PASS mode={} phase=arm lifecycle=active-save "
                                    + "owners=canonical schema=fresh winding=directed",
                            mode);
                    return;
                }
                level.setBlock(positions.get(positions.size() / 2), Blocks.AIR.defaultBlockState(), 3);
            } else if (ticks == 75) {
                verify(level, mode, 2, false);
                BlockPos middle = positions.get(positions.size() / 2);
                level.setBlock(middle, trackState, 3);
            } else if (ticks == 100) {
                verify(level, mode, 1, true);
                verifySerializedRoot(server, level);
                for (BlockPos pos : positions)
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            } else if (ticks == 130) {
                if (!Create.RAILWAYS.trackNetworks.isEmpty())
                    throw new IllegalStateException("native track cleanup left stale graphs");
                for (ChunkPos chunk : chunks(positions))
                    level.setChunkForced(chunk.x, chunk.z, false);
                complete = true;
                RingWorldMod.LOGGER.info(
                        "[create-train-graph-c2] PASS mode={} lifecycle=place-split-merge-remove "
                                + "phase={} owners=canonical schema=fresh winding=directed cleanup=0/0/0",
                        mode, phase());
            }
        } catch (Throwable failure) {
            failed = true;
            complete = true;
            RingWorldMod.LOGGER.error("[create-train-graph-c2] FAIL mode={}", mode, failure);
        }
    }

    public static boolean requested() {
        return System.getProperty(PROPERTY) != null;
    }

    public static boolean complete() {
        return complete;
    }

    public static boolean passed() {
        return complete && !failed;
    }

    public static void placeClientProbe(ServerLevel level, String mode) {
        // This physical-client gate requires all exact common targets to transform once.
        // Train-only gameplay does not otherwise resolve the tank connectivity utility.
        ConnectivityHandler.class.getName();
        positions = positions(level, mode);
        trackState = BuiltInRegistries.BLOCK.get(
                        ResourceLocation.fromNamespaceAndPath("create", "track"))
                .defaultBlockState()
                .setValue(TrackBlock.SHAPE, TrackShape.XO);
        for (ChunkPos chunk : chunks(positions)) level.setChunkForced(chunk.x, chunk.z, true);
        place(level, positions, trackState);
    }

    public static List<BlockPos> prepareCurveClientProbe(ServerLevel level) {
        return prepareCurveClientProbe(level, "high");
    }

    public static List<BlockPos> prepareCurveClientProbe(ServerLevel level, String route) {
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        int circumference = geometry.circumferenceBlocks();
        switch (route) {
            case "normal", "high", "low" -> { }
            default -> throw new IllegalArgumentException("unknown curve client route " + route);
        }
        // Ownership is identical for both routes. Only the client chart and
        // therefore the transient click/image direction differs.
        BlockPos first = route.equals("normal")
                ? new BlockPos(500, Y, Z + 8)
                : new BlockPos(circumference - 10, Y, Z + 8);
        BlockPos second = route.equals("normal")
                ? new BlockPos(514, Y, Z + 20)
                : new BlockPos(4, Y, Z + 20);
        for (int dx = -20; dx <= 20; dx++) {
            int x = geometry.wrapBlockX(first.getX() + dx);
            for (int z = Z; z <= Z + 28; z++) {
                level.setBlockAndUpdate(new BlockPos(x, Y - 1, z),
                        Blocks.WHITE_CONCRETE.defaultBlockState());
                for (int y = Y; y <= Y + 8; y++)
                    level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
            }
        }
        BlockState track = BuiltInRegistries.BLOCK.get(
                        ResourceLocation.fromNamespaceAndPath("create", "track"))
                .defaultBlockState();
        level.setBlockAndUpdate(first, track.setValue(TrackBlock.SHAPE, TrackShape.XO));
        level.setBlockAndUpdate(second, track.setValue(TrackBlock.SHAPE, TrackShape.ZO));
        if (Boolean.getBoolean(
                "ringworld.createCompatTrainCurveEmbeddingLifecycle")) {
            BlockPos motor = new BlockPos(
                    geometry.wrapBlockX(first.getX() - 6), Y, Z + 4);
            level.setBlockAndUpdate(motor,
                    BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(
                            "create", "creative_motor")).defaultBlockState());
        }
        for (ChunkPos chunk : chunks(List.of(first, second)))
            level.setChunkForced(chunk.x, chunk.z, true);
        for (var player : level.players()) {
            ItemStack tracks = new ItemStack(BuiltInRegistries.ITEM.get(
                    ResourceLocation.fromNamespaceAndPath("create", "track")), 64);
            player.getInventory().selected = 0;
            player.getInventory().setItem(0, tracks);
        }
        return List.of(first, second);
    }

    /** Adds native Create curves on separate Y planes for the render-density gate. */
    public static int addCurveClientDensity(
            ServerLevel level, List<BlockPos> endpoints, int totalCurves) {
        if (totalCurves < 2 || totalCurves > 16)
            throw new IllegalArgumentException("curve density must be in [2,16]");
        BezierConnection primary = null;
        BlockPos firstEndpoint = endpoints.getFirst();
        for (int dx = -20; dx <= 20 && primary == null; dx++) {
            for (int z = Z; z <= Z + 28 && primary == null; z++) {
                Object candidate = level.getBlockEntity(
                        new BlockPos(firstEndpoint.getX() + dx, Y, z));
                if (candidate == null || !candidate.getClass().getName().equals(
                        "com.simibubi.create.content.trains.track.TrackBlockEntity")) continue;
                primary = reflectedConnections(candidate).values().stream()
                        .filter(BezierConnection.class::isInstance)
                        .map(BezierConnection.class::cast).filter(BezierConnection::isPrimary)
                        .findFirst().orElse(null);
            }
        }
        if (primary == null)
            throw new IllegalStateException("base primary curve is unavailable for density setup");
        CompoundTag encodedPrimary = primary.write(BlockPos.ZERO);
        Vec3 firstAxis = curveVector(encodedPrimary, "Axes", 0);
        Vec3 firstNormal = curveVector(encodedPrimary, "Normals", 0);
        Vec3 firstStart = curveVector(encodedPrimary, "Starts", 0);
        if (level.players().isEmpty())
            throw new IllegalStateException("density setup requires the fixture player");
        var player = level.players().getFirst();
        BlockState firstState = level.getBlockState(endpoints.getFirst());
        BlockState secondState = level.getBlockState(endpoints.get(1));
        for (int index = 1; index < totalCurves; index++) {
            int dy = index * 3;
            BlockPos first = endpoints.getFirst().above(dy);
            BlockPos second = endpoints.get(1).above(dy);
            for (int dx = -20; dx <= 20; dx++) {
                for (int z = Z; z <= Z + 28; z++) {
                    level.setBlockAndUpdate(
                            new BlockPos(first.getX() + dx, Y + dy - 1, z),
                            Blocks.WHITE_CONCRETE.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(first, firstState);
            level.setBlockAndUpdate(second, secondState);
            ItemStack tracks = new ItemStack(BuiltInRegistries.ITEM.get(
                    ResourceLocation.fromNamespaceAndPath("create", "track")), 64);
            tracks.set(AllDataComponents.TRACK_CONNECTING_FROM,
                    new TrackPlacement.ConnectingFrom(
                            first, firstAxis, firstNormal,
                            firstStart.add(0.0, dy, 0.0)));
            TrackPlacement.tryConnect(
                    level, player, second, secondState, tracks, false, false);
            int connectedOwners = 0;
            for (int dx = -20; dx <= 20; dx++) {
                for (int z = Z; z <= Z + 28; z++) {
                    Object candidate = level.getBlockEntity(
                            new BlockPos(first.getX() + dx, Y + dy, z));
                    if (candidate != null && candidate.getClass().getName().equals(
                            "com.simibubi.create.content.trains.track.TrackBlockEntity")
                            && !reflectedConnections(candidate).isEmpty()) connectedOwners++;
                }
            }
            if (connectedOwners != 2) {
                throw new IllegalStateException("native density curve did not form at index " + index);
            }
        }
        return totalCurves;
    }

    private static Map<?, ?> reflectedConnections(Object owner) {
        try {
            Object value = owner.getClass().getMethod("getConnections").invoke(owner);
            if (value instanceof Map<?, ?> connections) return connections;
            throw new IllegalStateException("TrackBlockEntity connections are not a map");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact TrackBlockEntity density ABI drift", failure);
        }
    }

    private static Vec3 curveVector(CompoundTag curve, String field, int index) {
        ListTag values = curve.getList(field, Tag.TAG_COMPOUND);
        if (values.size() != 2) throw new IllegalStateException(
                "native curve " + field + " is not a pair");
        ListTag vector = values.getCompound(index).getList("V", Tag.TAG_DOUBLE);
        if (vector.size() != 3) throw new IllegalStateException(
                "native curve " + field + " vector is malformed");
        return new Vec3(vector.getDouble(0), vector.getDouble(1), vector.getDouble(2));
    }

    public static CurveProbeSnapshot curveClientProbeSnapshot(
            ServerLevel level, List<BlockPos> endpoints) {
        if (Create.RAILWAYS.trackNetworks.size() != 1)
            throw new IllegalStateException("curve probe requires exactly one graph");
        var graphEntry = Create.RAILWAYS.trackNetworks.entrySet().iterator().next();
        TrackGraph graph = graphEntry.getValue();
        int directed = 0;
        int curved = 0;
        int positive = 0;
        int negative = 0;
        java.util.ArrayList<String> lengths = new java.util.ArrayList<>();
        Set<TrackEdge> identities = Collections.newSetFromMap(new IdentityHashMap<>());
        for (TrackNodeLocation location : graph.getNodes()) {
            RingCreate610TrackRuntime.requireCanonical(
                    location, ((RingCreate610TrackGraphAccess) graph).ringworld$trackSchemaOrNull());
            TrackNode from = graph.locateNode(location);
            for (TrackEdge edge : graph.getConnectionsFrom(from).values()) {
                if (!identities.add(edge))
                    throw new IllegalStateException("curve probe repeats directed edge identity");
                directed++;
                int winding = ((RingCreate610TrackEdgeAccess) edge).ringworld$xWindingLaps();
                if (winding > 0) positive++;
                if (winding < 0) negative++;
                if (edge.isTurn()) curved++;
                double length = edge.getLength();
                if (!Double.isFinite(length) || length <= 0.0 || length >= 64.0)
                    throw new IllegalStateException("curve probe has non-compact edge length " + length);
                lengths.add(curveLocationIdentity(from.getLocation()) + "->"
                        + curveLocationIdentity(edge.node2.getLocation()) + "=" + length);
            }
        }
        int connections = 0;
        java.util.ArrayList<String> connectionOwners = new java.util.ArrayList<>();
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        BlockPos first = endpoints.getFirst();
        for (int dx = -20; dx <= 20; dx++) {
            int x = geometry.wrapBlockX(first.getX() + dx);
            for (int z = Z; z <= Z + 28; z++) {
                BlockPos owner = new BlockPos(x, Y, z);
                if (!(level.getBlockEntity(owner)
                        instanceof RingCreate610TrackBlockEntityAccess track)) continue;
                if (track.ringworld$connectionKeys().isEmpty()) continue;
                connectionOwners.add(owner.toShortString());
                for (BlockPos key : track.ringworld$connectionKeys()) {
                if (key.getX() < 0
                            || key.getX() >= geometry.circumferenceBlocks())
                    throw new IllegalStateException("curve TBE key is not canonical " + key);
                connections++;
                }
            }
        }
        boolean seam = Math.abs(endpoints.get(1).getX() - endpoints.getFirst().getX())
                > geometry.circumferenceBlocks() / 2;
        int expectedWinding = seam ? 1 : 0;
        if (curved != 2 || positive != expectedWinding
                || negative != expectedWinding || connections != 2)
            throw new IllegalStateException("curve probe shape mismatch directed=" + directed
                    + " curved=" + curved + " winding=" + positive + "/" + negative
                    + " connections=" + connections);
        Collections.sort(lengths);
        Collections.sort(connectionOwners);
        return new CurveProbeSnapshot(graphEntry.getKey(), graph.getNodes().size(), directed,
                curved, positive, negative, connections, String.join(",", lengths),
                String.join(",", connectionOwners));
    }

    private static String curveLocationIdentity(TrackNodeLocation location) {
        return location.dimension.location() + "@"
                + location.getX() + "/" + location.getY() + "/" + location.getZ()
                + "/" + location.yOffsetPixels;
    }

    public static CurvePointSnapshot curvePointSnapshot(
            ServerLevel level, List<BlockPos> endpoints) {
        CurveProbeSnapshot graphSnapshot = curveClientProbeSnapshot(level, endpoints);
        TrackGraph graph = Create.RAILWAYS.trackNetworks.get(graphSnapshot.graphId());
        if (graph == null)
            throw new IllegalStateException("curve point snapshot lost its graph owner");
        int references = 0;
        Set<TrackEdge> identities = Collections.newSetFromMap(new IdentityHashMap<>());
        for (TrackNodeLocation location : graph.getNodes()) {
            TrackNode from = graph.locateNode(location);
            for (TrackEdge edge : graph.getConnectionsFrom(from).values()) {
                if (!identities.add(edge))
                    throw new IllegalStateException(
                            "curve point snapshot repeats directed edge identity");
                references += edge.getEdgeData().getPoints().size();
            }
        }
        return new CurvePointSnapshot(graphSnapshot, references);
    }

    public static CurvePointInventory curvePointInventory(ServerLevel level) {
        if (Create.RAILWAYS.trackNetworks.size() != 1)
            throw new IllegalStateException("curve point inventory requires exactly one graph");
        TrackGraph graph = Create.RAILWAYS.trackNetworks.values().iterator().next();
        ArrayList<String> points = new ArrayList<>();
        appendCurvePoints(level, graph, EdgePointType.STATION, points);
        appendCurvePoints(level, graph, EdgePointType.SIGNAL, points);
        appendCurvePoints(level, graph, EdgePointType.OBSERVER, points);
        Collections.sort(points);
        return new CurvePointInventory(
                graph.getPoints(EdgePointType.STATION).size(),
                graph.getPoints(EdgePointType.SIGNAL).size(),
                graph.getPoints(EdgePointType.OBSERVER).size(),
                String.join(";", points));
    }

    private static <T extends TrackEdgePoint> void appendCurvePoints(
            ServerLevel level, TrackGraph graph, EdgePointType<T> type,
            List<String> target) {
        for (T point : graph.getPoints(type)) {
            String owner = point instanceof SingleBlockEntityEdgePoint single
                    ? single.getBlockEntityDimension().location() + "@"
                            + single.getBlockEntityPos().toShortString()
                    : "none";
            CompoundTag encoded = new CompoundTag();
            DimensionPalette dimensions = new DimensionPalette();
            point.write(encoded, level.registryAccess(), dimensions);
            dimensions.write(encoded);
            target.add(point.getType().getId() + "/" + point.getId()
                    + "/encoded=" + encoded + "/owner=" + owner);
        }
    }

    public static void removeCurveClientProbe(ServerLevel level, List<BlockPos> endpoints) {
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        BlockPos first = endpoints.getFirst();
        int density = Integer.getInteger("ringworld.createCompatTrainCurveDensity", 1);
        for (int dx = -20; dx <= 20; dx++) {
            int x = geometry.wrapBlockX(first.getX() + dx);
            for (int z = Z; z <= Z + 28; z++) {
                for (int y = Y; y <= Y + Math.max(0, density - 1) * 3; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    String blockId = BuiltInRegistries.BLOCK.getKey(
                            level.getBlockState(pos).getBlock()).toString();
                    if (blockId.startsWith("create:track")
                            || blockId.equals("create:creative_motor"))
                        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
            }
        }
        for (ChunkPos chunk : chunks(endpoints)) level.setChunkForced(chunk.x, chunk.z, false);
    }

    public static void extendClientProbe(ServerLevel level, String mode) {
        if (!"high".equals(mode))
            throw new IllegalStateException("C2 client incremental probe is qualified only for high mode");
        int circumference = RingWorldServer.geometryFor(level).circumferenceBlocks();
        BlockPos extension = new BlockPos(4, Y, Z);
        if (positions.contains(extension))
            throw new IllegalStateException("C2 client graph extension is already present");
        if (extension.getX() < 0 || extension.getX() >= circumference)
            throw new IllegalStateException("C2 client extension is non-canonical");
        List<BlockPos> extended = new ArrayList<>(positions);
        extended.add(extension);
        positions = List.copyOf(extended);
        place(level, List.of(extension), trackState);
    }

    public static void removeClientProbe(ServerLevel level) {
        for (BlockPos pos : positions) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    public static void releaseClientProbeChunks(ServerLevel level) {
        for (ChunkPos chunk : chunks(positions)) level.setChunkForced(chunk.x, chunk.z, false);
    }

    public static void prepareClientProbeForDurableSave(ServerLevel level) {
        double normalX = RingWorldServer.geometryFor(level).circumferenceBlocks() / 2.0 + 0.5;
        for (var player : level.players()) player.teleportTo(normalX, Y + 4.0, Z + 0.5);
        releaseClientProbeChunks(level);
    }

    public static boolean clientProbeForceTicketsReleased(ServerLevel level) {
        for (ChunkPos chunk : chunks(positions)) {
            if (level.getForcedChunks().contains(chunk.toLong())) return false;
        }
        return true;
    }

    public static ClientProbeSnapshot clientProbeSnapshot(ServerLevel level, String mode) {
        if (Create.RAILWAYS.trackNetworks.size() != 1)
            throw new IllegalStateException("C2 client probe requires exactly one server graph");
        var entry = Create.RAILWAYS.trackNetworks.entrySet().iterator().next();
        TrackGraph graph = entry.getValue();
        int directedEdges = 0;
        int nonzeroWindings = 0;
        Set<TrackEdge> edges = Collections.newSetFromMap(new IdentityHashMap<>());
        for (TrackNodeLocation location : graph.getNodes()) {
            TrackNode from = graph.locateNode(location);
            for (TrackEdge edge : graph.getConnectionsFrom(from).values()) {
                if (!edges.add(edge))
                    throw new IllegalStateException("C2 client probe repeats one edge identity");
                directedEdges++;
                if (((RingCreate610TrackEdgeAccess) edge).ringworld$xWindingLaps() != 0)
                    nonzeroWindings++;
            }
        }
        return new ClientProbeSnapshot(entry.getKey(), graph.getNodes().size(), directedEdges,
                nonzeroWindings, identitySnapshot(level, mode).trim());
    }

    private static void place(ServerLevel level, List<BlockPos> ordered, BlockState state) {
        for (BlockPos pos : ordered) {
            if (pos.getX() < 0 || pos.getX() >= RingWorldServer.geometryFor(level).circumferenceBlocks())
                throw new IllegalStateException("fixture attempted a non-canonical track owner: " + pos);
            level.setBlock(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            level.setBlock(pos, state, 3);
        }
    }

    private static void verifySourceBlocks(ServerLevel level, boolean expectedPresent) {
        for (BlockPos pos : positions) {
            boolean present = level.getBlockState(pos).getBlock() == trackState.getBlock();
            if (present != expectedPresent)
                throw new IllegalStateException("durable track source mismatch at " + pos);
        }
    }

    private static void verifySerializedRoot(MinecraftServer server, ServerLevel level) {
        CompoundTag root = RailwaySavedData.load(server)
                .save(new CompoundTag(), server.registryAccess());
        RingTrackCompatibilitySchema schema = RingCreate610TrackRuntime.schemaFor(level);
        RingCreate610TrackSchemaNbt.validateFreshRoot(root, schema);

        CompoundTag legacy = root.copy();
        legacy.remove(RingTrackCompatibilityFields.ROOT_SCHEMA);
        expectSchemaConflict(legacy, schema, "nonempty legacy");

        CompoundTag mismatch = root.copy();
        mismatch.getCompound(RingTrackCompatibilityFields.ROOT_SCHEMA)
                .putInt(RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                        schema.circumferenceBlocks() * 2);
        expectSchemaConflict(mismatch, schema, "incompatible root");

        CompoundTag partial = root.copy();
        partial.getCompound(RingTrackCompatibilityFields.ROOT_SCHEMA)
                .remove(RingTrackCompatibilityFields.CREATE_VERSION);
        expectSchemaConflict(partial, schema, "partial or foreign");

        CompoundTag missingWinding = root.copy();
        ListTag graphs = missingWinding.getList("RailGraphs", Tag.TAG_COMPOUND);
        ListTag nodes = graphs.getCompound(0).getList("Nodes", Tag.TAG_COMPOUND);
        ListTag connections = nodes.getCompound(0).getList("Connections", Tag.TAG_COMPOUND);
        connections.getCompound(0).getCompound("EdgeData")
                .remove(RingTrackCompatibilityFields.EDGE_X_WINDING);
        expectSchemaConflict(missingWinding, schema, "missing winding");

        RingCreate610TrackSchemaNbt.validateFreshRoot(root, schema);
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2] schema-rejections=legacy,mismatch,partial,missing-winding original=unchanged");
    }

    private static void expectSchemaConflict(
            CompoundTag root, RingTrackCompatibilitySchema schema, String expectedDetail) {
        try {
            RingCreate610TrackSchemaNbt.validateFreshRoot(root, schema);
        } catch (IllegalStateException expected) {
            if (expected.getMessage() != null && expected.getMessage().contains(expectedDetail)) return;
            throw new IllegalStateException(
                    "unexpected schema conflict for " + expectedDetail, expected);
        }
        throw new IllegalStateException("schema mutation was accepted: " + expectedDetail);
    }

    private static void persistReopenIdentity(ServerLevel level, String mode) throws Exception {
        String snapshot = identitySnapshot(level, mode);
        Files.writeString(REOPEN_EVIDENCE, snapshot, StandardCharsets.UTF_8);
        RingWorldMod.LOGGER.info("[create-train-graph-c2] durable-owner arm {}", snapshot.trim());
    }

    private static void requireReopenIdentity(ServerLevel level, String mode) throws Exception {
        if (!Files.isRegularFile(REOPEN_EVIDENCE))
            throw new IllegalStateException("missing durable graph owner evidence " + REOPEN_EVIDENCE);
        String expected = Files.readString(REOPEN_EVIDENCE, StandardCharsets.UTF_8);
        String observed = identitySnapshot(level, mode);
        if (!expected.equals(observed)) {
            throw new IllegalStateException(
                    "durable graph identity changed: expected " + expected.trim()
                            + ", observed " + observed.trim());
        }
        RingWorldMod.LOGGER.info("[create-train-graph-c2] durable-owner reopen {}", observed.trim());
    }

    private static String identitySnapshot(ServerLevel level, String mode) {
        if (Create.RAILWAYS.trackNetworks.size() != 1)
            throw new IllegalStateException("durable snapshot requires exactly one graph");
        var entry = Create.RAILWAYS.trackNetworks.entrySet().iterator().next();
        TrackGraph graph = entry.getValue();
        List<String> owners = graph.getNodes().stream()
                .map(location -> location.dimension.location() + ":"
                        + location.getX() + "," + location.getY() + "," + location.getZ()
                        + "," + location.yOffsetPixels)
                .sorted()
                .toList();
        RingTrackCompatibilitySchema schema =
                ((RingCreate610TrackGraphAccess) graph).ringworld$trackSchemaOrNull();
        RingCreate610TrackRuntime.schemaFor(level).requireCompatible(schema);
        return "mode=" + mode + " graph=" + entry.getKey() + " owners=" + owners
                + " schema=" + schema + System.lineSeparator();
    }

    private static String phase() {
        return System.getProperty(PHASE_PROPERTY, "lifecycle");
    }

    private static void verify(
            ServerLevel level, String mode, int expectedGraphs, boolean requireConnected) {
        if (Create.RAILWAYS.trackNetworks.size() != expectedGraphs)
            throw new IllegalStateException("expected " + expectedGraphs + " graphs, observed "
                    + Create.RAILWAYS.trackNetworks.size());
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        int totalNodes = 0;
        int totalDirectedEdges = 0;
        int nonzeroWindings = 0;
        double maxLength = 0.0;
        double maxBoundsWidth = 0.0;
        Set<TrackNodeLocation> allOwners = new HashSet<>();
        for (TrackGraph graph : Create.RAILWAYS.trackNetworks.values()) {
            RingCreate610TrackGraphAccess graphAccess = (RingCreate610TrackGraphAccess) graph;
            graphAccess.ringworld$trackSchemaOrNull().requireCompatible(
                    RingCreate610TrackRuntime.schemaFor(level));
            if (!graphAccess.ringworld$trackReady())
                throw new IllegalStateException("server graph is pending");
            Set<TrackEdge> edges = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<Long, Integer> directed = new HashMap<>();
            for (TrackNodeLocation location : graph.getNodes()) {
                if (!allOwners.add(location))
                    throw new IllegalStateException("duplicate canonical track owner " + location);
                RingCreate610TrackRuntime.requireCanonical(location, graphAccess.ringworld$trackSchemaOrNull());
                TrackNode from = graph.locateNode(location);
                totalNodes++;
                for (Map.Entry<TrackNode, TrackEdge> entry : graph.getConnectionsFrom(from).entrySet()) {
                    TrackNode to = entry.getKey();
                    TrackEdge edge = entry.getValue();
                    if (!edges.add(edge))
                        throw new IllegalStateException("one directed edge identity is stored twice");
                    RingCreate610TrackEdgeAccess edgeAccess = (RingCreate610TrackEdgeAccess) edge;
                    if (!edgeAccess.ringworld$trackReady())
                        throw new IllegalStateException("server edge is pending");
                    int winding = edgeAccess.ringworld$xWindingLaps();
                    if (winding != 0) nonzeroWindings++;
                    directed.put(pair(from.getNetId(), to.getNetId()), winding);
                    double length = edge.getLength();
                    if (!Double.isFinite(length) || length <= 0.0 || length >= 32.0)
                        throw new IllegalStateException("non-compact directed edge length " + length);
                    Vec3 start = edge.getPosition(graph, 0.0);
                    Vec3 end = edge.getPosition(graph, 1.0);
                    if (Math.abs(start.distanceTo(end) - length) > 1.0e-6)
                        throw new IllegalStateException("edge position and length disagree");
                    maxLength = Math.max(maxLength, length);
                    totalDirectedEdges++;
                }
            }
            for (Map.Entry<Long, Integer> entry : directed.entrySet()) {
                int from = (int) (entry.getKey() >> 32);
                int to = (int) (long) entry.getKey();
                Integer reverse = directed.get(pair(to, from));
                if (reverse == null || reverse != Math.negateExact(entry.getValue()))
                    throw new IllegalStateException("directed winding is not reverse-paired");
            }
            TrackGraphBounds bounds = graph.getBounds(level);
            AABB box = bounds.box;
            if (box != null) maxBoundsWidth = Math.max(maxBoundsWidth, box.getXsize());
        }
        if (requireConnected && (totalNodes < 2 || totalDirectedEdges < 2))
            throw new IllegalStateException("connected graph is missing native nodes/edges");
        boolean seam = !"normal".equals(mode);
        if (requireConnected && seam && nonzeroWindings != 2)
            throw new IllegalStateException("seam graph must have one +/- winding pair, observed "
                    + nonzeroWindings);
        if (requireConnected && !seam && nonzeroWindings != 0)
            throw new IllegalStateException("normal graph unexpectedly has winding");
        for (BlockPos pos : positions) {
            boolean removedMiddle = expectedGraphs == 2 && pos.equals(positions.get(positions.size() / 2));
            boolean present = level.getBlockState(pos).getBlock() == trackState.getBlock();
            if (present == removedMiddle)
                throw new IllegalStateException("canonical source block inventory mismatch at " + pos);
        }
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2] state mode={} graphs={} nodes={} directedEdges={} "
                        + "nonzeroWindings={} maxLength={} canonicalBoundsWidth={} boundsClass={}",
                mode, expectedGraphs, totalNodes, totalDirectedEdges, nonzeroWindings,
                maxLength, maxBoundsWidth,
                maxBoundsWidth >= geometry.circumferenceBlocks() / 2.0 ? "canonical-wide" : "compact");
    }

    private static List<BlockPos> positions(ServerLevel level, String mode) {
        int circumference = RingWorldServer.geometryFor(level).circumferenceBlocks();
        List<BlockPos> ordered = new ArrayList<>();
        switch (mode) {
            case "normal" -> {
                for (int x = 96; x <= 102; x++) ordered.add(new BlockPos(x, Y, Z));
            }
            case "high" -> {
                for (int x = circumference - 3; x < circumference; x++)
                    ordered.add(new BlockPos(x, Y, Z));
                for (int x = 0; x <= 3; x++) ordered.add(new BlockPos(x, Y, Z));
            }
            case "low" -> {
                for (int x = 3; x >= 0; x--) ordered.add(new BlockPos(x, Y, Z));
                for (int x = circumference - 1; x >= circumference - 3; x--)
                    ordered.add(new BlockPos(x, Y, Z));
            }
            default -> throw new IllegalStateException("unknown train graph C2 mode " + mode);
        }
        return List.copyOf(ordered);
    }

    private static long pair(int from, int to) {
        return ((long) from << 32) | (to & 0xffffffffL);
    }

    private static Set<ChunkPos> chunks(List<BlockPos> blocks) {
        Set<ChunkPos> chunks = new HashSet<>();
        for (BlockPos pos : blocks) chunks.add(new ChunkPos(pos));
        return chunks;
    }
}
