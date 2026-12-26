package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilityFields;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import dev.ringworld.world.RingTrackMigration;
import dev.ringworld.world.RingTrackNbt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import org.junit.jupiter.api.Test;

class RingCreate610TrackSchemaNbtTest {
    private static final RingTrackCompatibilitySchema SCHEMA =
            new RingTrackCompatibilitySchema(1, 2_048, "6.0.10");

    @Test
    void freshRuntimeSchemaIsACommonAnalyzerNoOp() {
        CompoundTag root = freshRoot();
        RingCreate610TrackSchemaNbt.writeFreshRoot(root, SCHEMA);
        RingCreate610TrackSchemaNbt.validateFreshRoot(root, SCHEMA);

        RingTrackNbt.CompoundValue immutable = (RingTrackNbt.CompoundValue) toImmutable(root);
        RingTrackMigration.Analysis analysis = RingTrackMigration.analyze(immutable, SCHEMA);
        assertEquals(RingTrackMigration.Outcome.READY, analysis.outcome(),
                analysis.diagnostics().toString());
        assertSame(analysis.source(), analysis.candidate());
    }

    @Test
    void commonLegacyCandidateUsesTheRuntimeVocabularyWithoutTranslation() {
        CompoundTag legacy = legacyAliasRoot();
        RingTrackNbt.CompoundValue immutable = (RingTrackNbt.CompoundValue) toImmutable(legacy);
        RingTrackMigration.Analysis analysis = RingTrackMigration.analyze(immutable, SCHEMA);
        assertEquals(RingTrackMigration.Outcome.MIGRATABLE, analysis.outcome(),
                analysis.diagnostics().toString());
        assertEquals(RingTrackMigration.Outcome.READY,
                RingTrackMigration.analyze(analysis.candidate(), SCHEMA).outcome());

        CompoundTag candidate = (CompoundTag) toMinecraft(analysis.candidate());
        RingCreate610TrackSchemaNbt.validateFreshRoot(candidate, SCHEMA);
        CompoundTag marker = candidate.getCompound(RingTrackCompatibilityFields.ROOT_SCHEMA);
        assertEquals(SCHEMA.schemaVersion(),
                marker.getInt(RingTrackCompatibilityFields.SCHEMA));
    }

    @Test
    void optionalFrozenE1ACandidatePassesTheRuntimeValidator() throws IOException {
        String raw = System.getProperty("ringworld.trackMigrationDryRun");
        if (raw == null || raw.isBlank()) raw = System.getenv("RINGWORLD_TRACK_MIGRATION_DRY_RUN");
        if (raw == null || raw.isBlank()) return;
        RingTrackNbt.CompoundValue source = RingTrackNbt.readCompressed(Path.of(raw));
        RingTrackMigration.Analysis analysis = RingTrackMigration.analyze(source, SCHEMA);
        assertEquals(RingTrackMigration.Outcome.MIGRATABLE, analysis.outcome(),
                analysis.diagnostics().toString());
        RingTrackNbt.CompoundValue candidate = analysis.candidate();
        RingTrackNbt.Value payload = candidate.get("DimensionPalette") == null
                ? candidate.get("data") : candidate;
        RingCreate610TrackSchemaNbt.validateFreshRoot(
                (CompoundTag) toMinecraft(payload), SCHEMA);
    }

    @Test
    void exactRuntimeSchemaRejectsEveryAmbiguousOwnerShape() {
        CompoundTag noncanonical = exactFreshRoot();
        location(noncanonical, 0, 0).putIntArray("Pos", new int[] {4_096, 240, 265});
        assertConflict(noncanonical);

        CompoundTag duplicateUuid = exactFreshRoot();
        duplicateUuid.getList("RailGraphs", Tag.TAG_COMPOUND)
                .add(duplicateUuid.getList("RailGraphs", Tag.TAG_COMPOUND)
                        .getCompound(0).copy());
        assertConflict(duplicateUuid);

        CompoundTag duplicateOwner = exactFreshRoot();
        CompoundTag copiedGraph = duplicateOwner.getList("RailGraphs", Tag.TAG_COMPOUND)
                .getCompound(0).copy();
        copiedGraph.putUUID("Id", new UUID(7, 8));
        duplicateOwner.getList("RailGraphs", Tag.TAG_COMPOUND).add(copiedGraph);
        assertConflict(duplicateOwner);

        CompoundTag duplicateDirected = exactFreshRoot();
        ListTag outgoing = node(duplicateDirected, 0, 0)
                .getList("Connections", Tag.TAG_COMPOUND);
        outgoing.add(outgoing.getCompound(0).copy());
        assertConflict(duplicateDirected);

        CompoundTag reverseMismatch = exactFreshRoot();
        edge(reverseMismatch, 0, 0, 0).putInt(
                RingTrackCompatibilityFields.EDGE_X_WINDING, 1);
        assertConflict(reverseMismatch);

        CompoundTag dimensionIndex = exactFreshRoot();
        location(dimensionIndex, 0, 0).putInt("D", 9);
        assertConflict(dimensionIndex);

        CompoundTag duplicateDimension = exactFreshRoot();
        duplicateDimension.getList("DimensionPalette", Tag.TAG_COMPOUND)
                .add(duplicateDimension.getList("DimensionPalette", Tag.TAG_COMPOUND)
                        .getCompound(0).copy());
        assertConflict(duplicateDimension);
    }

    @Test
    void exactBezierShapeIsAcceptedByBothLayersAndMalformedShapeFailsClosed() {
        CompoundTag curved = freshRoot();
        curve(edge(curved, 0, 0, 0), false);
        curve(edge(curved, 0, 1, 0), true);
        RingCreate610TrackSchemaNbt.writeFreshRoot(curved, SCHEMA);
        RingCreate610TrackSchemaNbt.validateFreshRoot(curved, SCHEMA);
        RingTrackMigration.Analysis analysis = RingTrackMigration.analyze(
                (RingTrackNbt.CompoundValue) toImmutable(curved), SCHEMA);
        assertEquals(RingTrackMigration.Outcome.READY, analysis.outcome(),
                analysis.diagnostics().toString());

        CompoundTag malformed = curved.copy();
        edge(malformed, 0, 0, 0).remove("Axes");
        assertConflict(malformed);
        assertEquals(RingTrackMigration.Outcome.CONFLICT,
                RingTrackMigration.analyze(
                        (RingTrackNbt.CompoundValue) toImmutable(malformed), SCHEMA).outcome());
    }

    @Test
    void seamBezierAllowsWholeImageReverseStartsAndDirectedSignals() {
        CompoundTag curved = freshRoot();
        location(curved, 0, 0).putIntArray("Pos", new int[] {4_092, 240, 265});
        location(curved, 0, 1).putIntArray("Pos", new int[] {8, 240, 265});
        CompoundTag forward = edge(curved, 0, 0, 0);
        CompoundTag reverse = edge(curved, 0, 1, 0);
        forward.putInt(RingTrackCompatibilityFields.EDGE_X_WINDING, 1);
        reverse.putInt(RingTrackCompatibilityFields.EDGE_X_WINDING, -1);
        curve(forward, false,
                new BlockPos(2_046, 120, 132), new BlockPos(4, 120, 132),
                2_046.0, 2_052.0);
        curve(reverse, true,
                new BlockPos(4, 120, 132), new BlockPos(2_046, 120, 132),
                4.0, -2.0);
        forward.getCompound("Signals").putInt("ForwardOnly", 4);
        reverse.getCompound("Signals").putInt("ReverseOnly", 9);
        RingCreate610TrackSchemaNbt.writeFreshRoot(curved, SCHEMA);

        RingCreate610TrackSchemaNbt.validateFreshRoot(curved, SCHEMA);
        assertEquals(RingTrackMigration.Outcome.READY,
                RingTrackMigration.analyze(
                        (RingTrackNbt.CompoundValue) toImmutable(curved), SCHEMA).outcome());

        ListTag starts = reverse.getList("Starts", Tag.TAG_COMPOUND);
        starts.getCompound(0).getList("V", Tag.TAG_DOUBLE).set(0, DoubleTag.valueOf(4.25));
        assertConflict(curved);
    }

    @Test
    void netherTracksRequireTheirOwnMarkedWorldAndReciprocalSeamEdges() {
        CompoundTag root = exactFreshRoot();
        root.getList("DimensionPalette", Tag.TAG_COMPOUND).getCompound(0)
                .putString("Id", "minecraft:the_nether");
        location(root, 0, 0).putIntArray("Pos", new int[]{4094, 240, 265});
        location(root, 0, 1).putIntArray("Pos", new int[]{2, 240, 265});
        edge(root, 0, 0, 0).putInt(RingTrackCompatibilityFields.EDGE_X_WINDING, 1);
        edge(root, 0, 1, 0).putInt(RingTrackCompatibilityFields.EDGE_X_WINDING, -1);
        assertConflict(root);
        var previous = RingNether.forGraph();
        RingNether.setClientGeometry(new RingGeometry(416, 2048).netherTorus());
        try {
            RingCreate610TrackSchemaNbt.validateFreshRoot(root, SCHEMA);
            CompoundTag mismatch = root.copy();
            edge(mismatch, 0, 1, 0).putInt(RingTrackCompatibilityFields.EDGE_X_WINDING, 0);
            assertConflict(mismatch);
            CompoundTag outside = root.copy();
            location(outside, 0, 0).putIntArray("Pos", new int[]{4094, 240, 6656});
            assertConflict(outside);
            CompoundTag cross = root.copy();
            CompoundTag other = new CompoundTag();
            other.putString("Id", "minecraft:overworld");
            cross.getList("DimensionPalette", Tag.TAG_COMPOUND).add(other);
            location(cross, 0, 0).putInt("D", 1);
            assertConflict(cross);
        } finally {
            RingNether.setClientGeometry(previous);
        }
        assertConflict(root);
    }

    private static CompoundTag exactFreshRoot() {
        CompoundTag root = freshRoot();
        RingCreate610TrackSchemaNbt.writeFreshRoot(root, SCHEMA);
        RingCreate610TrackSchemaNbt.validateFreshRoot(root, SCHEMA);
        return root;
    }

    private static CompoundTag freshRoot() {
        CompoundTag root = baseRoot();
        CompoundTag graph = graph(new UUID(1, 2), 1_042, 1_024);
        root.getList("RailGraphs", Tag.TAG_COMPOUND).add(graph);
        root.getList("SignalBlocks", Tag.TAG_COMPOUND).add(signal(graph.getIntArray("Id")));
        return root;
    }

    private static CompoundTag legacyAliasRoot() {
        CompoundTag root = baseRoot();
        CompoundTag first = graph(new UUID(1, 2), 0, 10);
        CompoundTag second = graph(new UUID(3, 4), 4_096, 4_106);
        removeWindings(first);
        removeWindings(second);
        root.getList("RailGraphs", Tag.TAG_COMPOUND).add(first);
        root.getList("RailGraphs", Tag.TAG_COMPOUND).add(second);
        root.getList("SignalBlocks", Tag.TAG_COMPOUND).add(signal(first.getIntArray("Id")));
        root.getList("SignalBlocks", Tag.TAG_COMPOUND).add(signal(second.getIntArray("Id")));
        return root;
    }

    private static CompoundTag baseRoot() {
        CompoundTag root = new CompoundTag();
        ListTag dimensions = new ListTag();
        CompoundTag overworld = new CompoundTag();
        overworld.putString("Id", "minecraft:overworld");
        dimensions.add(overworld);
        root.put("DimensionPalette", dimensions);
        root.put("RailGraphs", new ListTag());
        root.put("SignalBlocks", new ListTag());
        root.put("Trains", new ListTag());
        return root;
    }

    private static CompoundTag graph(UUID id, int firstX, int secondX) {
        CompoundTag graph = new CompoundTag();
        graph.putUUID("Id", id);
        graph.putInt("Color", -65_470);
        ListTag nodes = new ListTag();
        nodes.add(trackNode(firstX, 1, 0));
        nodes.add(trackNode(secondX, 0, 0));
        graph.put("Nodes", nodes);
        CompoundTag points = new CompoundTag();
        points.put("create:observer", new ListTag());
        points.put("create:signal", new ListTag());
        points.put("create:station", new ListTag());
        graph.put("Points", points);
        return graph;
    }

    private static CompoundTag trackNode(int x, int to, int winding) {
        CompoundTag node = new CompoundTag();
        CompoundTag location = new CompoundTag();
        location.putInt("D", 0);
        location.putIntArray("Pos", new int[] {x, 240, 265});
        node.put("Location", location);
        ListTag normal = new ListTag();
        normal.add(DoubleTag.valueOf(0));
        normal.add(DoubleTag.valueOf(1));
        normal.add(DoubleTag.valueOf(0));
        node.put("Normal", normal);
        ListTag connections = new ListTag();
        CompoundTag connection = new CompoundTag();
        connection.putInt("To", to);
        CompoundTag edge = new CompoundTag();
        edge.putString("Material", "create:andesite");
        edge.put("Signals", new CompoundTag());
        edge.putInt(RingTrackCompatibilityFields.EDGE_X_WINDING, winding);
        connection.put("EdgeData", edge);
        connections.add(connection);
        node.put("Connections", connections);
        return node;
    }

    private static CompoundTag signal(int[] id) {
        CompoundTag signal = new CompoundTag();
        signal.putString("Color", "YELLOW");
        signal.put("Connected", new ListTag());
        signal.putByte("Fallback", (byte) 1);
        signal.putIntArray("Id", id);
        return signal;
    }

    private static void removeWindings(CompoundTag graph) {
        for (Tag nodeTag : graph.getList("Nodes", Tag.TAG_COMPOUND)) {
            for (Tag connectionTag : ((CompoundTag) nodeTag)
                    .getList("Connections", Tag.TAG_COMPOUND)) {
                ((CompoundTag) connectionTag).getCompound("EdgeData")
                        .remove(RingTrackCompatibilityFields.EDGE_X_WINDING);
            }
        }
    }

    private static ListTag positions() {
        ListTag positions = new ListTag();
        CompoundTag first = new CompoundTag();
        first.putIntArray("Pos", new int[] {0, 120, 0});
        CompoundTag second = new CompoundTag();
        second.putIntArray("Pos", new int[] {4, 120, 4});
        positions.add(first);
        positions.add(second);
        return positions;
    }

    private static void curve(CompoundTag edge, boolean reverse) {
        BlockPos firstOwner = reverse ? new BlockPos(512, 120, 132)
                : new BlockPos(521, 120, 132);
        BlockPos secondOwner = reverse ? new BlockPos(521, 120, 132)
                : new BlockPos(512, 120, 132);
        curve(edge, reverse, firstOwner, secondOwner,
                firstOwner.getX(), secondOwner.getX());
    }

    private static void curve(
            CompoundTag edge, boolean reverse, BlockPos firstOwner, BlockPos secondOwner,
            double firstStartX, double secondStartX) {
        edge.putByte("Girder", (byte) 0);
        edge.putByte("Primary", (byte) (reverse ? 0 : 1));
        edge.put("Positions", pair(position(firstOwner), position(secondOwner)));
        edge.put("Starts", pair(
                vector(firstStartX, 120.0, 132.5),
                vector(secondStartX, 120.0, 132.5)));
        edge.put("Axes", pair(
                vector(reverse ? -1.0 : 1.0, 0.0, 0.0),
                vector(reverse ? 1.0 : -1.0, 0.0, 0.0)));
        edge.put("Normals", pair(vector(0.0, 1.0, 0.0), vector(0.0, 1.0, 0.0)));
    }

    private static CompoundTag position(BlockPos value) {
        CompoundTag tag = new CompoundTag();
        tag.put("Pos", NbtUtils.writeBlockPos(value));
        return tag;
    }

    private static CompoundTag vector(double x, double y, double z) {
        CompoundTag tag = new CompoundTag();
        ListTag values = new ListTag();
        values.add(DoubleTag.valueOf(x));
        values.add(DoubleTag.valueOf(y));
        values.add(DoubleTag.valueOf(z));
        tag.put("V", values);
        return tag;
    }

    private static ListTag pair(CompoundTag first, CompoundTag second) {
        ListTag pair = new ListTag();
        pair.add(first);
        pair.add(second);
        return pair;
    }

    private static CompoundTag node(CompoundTag root, int graph, int node) {
        return root.getList("RailGraphs", Tag.TAG_COMPOUND).getCompound(graph)
                .getList("Nodes", Tag.TAG_COMPOUND).getCompound(node);
    }

    private static CompoundTag location(CompoundTag root, int graph, int node) {
        return node(root, graph, node).getCompound("Location");
    }

    private static CompoundTag edge(CompoundTag root, int graph, int node, int connection) {
        return node(root, graph, node).getList("Connections", Tag.TAG_COMPOUND)
                .getCompound(connection).getCompound("EdgeData");
    }

    private static void assertConflict(CompoundTag root) {
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackSchemaNbt.validateFreshRoot(root, SCHEMA));
    }

    private static RingTrackNbt.Value toImmutable(Tag tag) {
        if (tag instanceof ByteTag value) return new RingTrackNbt.ByteValue(value.getAsByte());
        if (tag instanceof ShortTag value) return new RingTrackNbt.ShortValue(value.getAsShort());
        if (tag instanceof IntTag value) return new RingTrackNbt.IntValue(value.getAsInt());
        if (tag instanceof LongTag value) return new RingTrackNbt.LongValue(value.getAsLong());
        if (tag instanceof FloatTag value) return new RingTrackNbt.FloatValue(value.getAsFloat());
        if (tag instanceof DoubleTag value) return new RingTrackNbt.DoubleValue(value.getAsDouble());
        if (tag instanceof ByteArrayTag value)
            return new RingTrackNbt.ByteArrayValue(value.getAsByteArray());
        if (tag instanceof StringTag value)
            return new RingTrackNbt.StringValue(value.getAsString());
        if (tag instanceof ListTag value) {
            List<RingTrackNbt.Value> children = new ArrayList<>(value.size());
            for (Tag child : value) children.add(toImmutable(child));
            return new RingTrackNbt.ListValue(value.getElementType(), children);
        }
        if (tag instanceof CompoundTag value) {
            Map<String, RingTrackNbt.Value> children = new LinkedHashMap<>();
            for (String key : value.getAllKeys()) children.put(key, toImmutable(value.get(key)));
            return new RingTrackNbt.CompoundValue(children);
        }
        if (tag instanceof IntArrayTag value)
            return new RingTrackNbt.IntArrayValue(value.getAsIntArray());
        if (tag instanceof LongArrayTag value)
            return new RingTrackNbt.LongArrayValue(value.getAsLongArray());
        throw new IllegalArgumentException("unsupported Minecraft NBT tag " + tag.getClass());
    }

    private static Tag toMinecraft(RingTrackNbt.Value value) {
        if (value instanceof RingTrackNbt.ByteValue v) return ByteTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.ShortValue v) return ShortTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.IntValue v) return IntTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.LongValue v) return LongTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.FloatValue v) return FloatTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.DoubleValue v) return DoubleTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.ByteArrayValue v) return new ByteArrayTag(v.value());
        if (value instanceof RingTrackNbt.StringValue v) return StringTag.valueOf(v.value());
        if (value instanceof RingTrackNbt.ListValue v) {
            ListTag list = new ListTag();
            for (RingTrackNbt.Value child : v.values()) list.add(toMinecraft(child));
            return list;
        }
        if (value instanceof RingTrackNbt.CompoundValue v) {
            CompoundTag compound = new CompoundTag();
            v.values().forEach((key, child) -> compound.put(key, toMinecraft(child)));
            return compound;
        }
        if (value instanceof RingTrackNbt.IntArrayValue v) return new IntArrayTag(v.value());
        if (value instanceof RingTrackNbt.LongArrayValue v) return new LongArrayTag(v.value());
        throw new IllegalArgumentException("unsupported immutable NBT value " + value.getClass());
    }
}
