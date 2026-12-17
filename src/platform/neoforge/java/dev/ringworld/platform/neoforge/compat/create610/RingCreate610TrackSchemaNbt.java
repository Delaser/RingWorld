package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingTrackCompatibilityFields;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import dev.ringworld.world.RingTrackCurveNbt;
import dev.ringworld.world.RingTrackCurveNormalization;
import dev.ringworld.world.RingTrackNbt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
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

/** Exact fresh-save schema validation; legacy replacement remains disabled until E1C4. */
public final class RingCreate610TrackSchemaNbt {
    private static final String OVERWORLD = "minecraft:overworld";

    private RingCreate610TrackSchemaNbt() { }

    public static void validateFreshRoot(
            CompoundTag root, RingTrackCompatibilitySchema expected) {
        ListTag graphs = compoundList(root, "RailGraphs");
        boolean hasSchema = root.contains(RingTrackCompatibilityFields.ROOT_SCHEMA,
                Tag.TAG_COMPOUND);
        if (!hasSchema) {
            if (root.contains(RingTrackCompatibilityFields.ROOT_SCHEMA))
                throw conflict("malformed root compatibility marker");
            if (!graphs.isEmpty())
                throw conflict("nonempty legacy Create graph requires E1C4 migration");
            return;
        }
        RingTrackCompatibilitySchema observed = readExactSchema(root);
        try {
            expected.requireCompatible(observed);
        } catch (IllegalArgumentException exception) {
            throw conflict("incompatible root compatibility marker", exception);
        }
        validateExactGraphs(root, graphs, expected);
    }

    public static void writeFreshRoot(
            CompoundTag root, RingTrackCompatibilitySchema schema) {
        CompoundTag marker = new CompoundTag();
        marker.putInt(RingTrackCompatibilityFields.SCHEMA, schema.schemaVersion());
        marker.putInt(RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                schema.circumferenceBlocks());
        marker.putString(RingTrackCompatibilityFields.CREATE_VERSION, schema.createVersion());
        root.put(RingTrackCompatibilityFields.ROOT_SCHEMA, marker);
    }

    private static RingTrackCompatibilitySchema readExactSchema(CompoundTag root) {
        CompoundTag marker = root.getCompound(RingTrackCompatibilityFields.ROOT_SCHEMA);
        Set<String> expectedKeys = Set.of(
                RingTrackCompatibilityFields.SCHEMA,
                RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                RingTrackCompatibilityFields.CREATE_VERSION);
        if (!marker.getAllKeys().equals(expectedKeys))
            throw conflict("partial or foreign root compatibility marker");
        if (!marker.contains(RingTrackCompatibilityFields.SCHEMA, Tag.TAG_INT)
                || !marker.contains(RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS,
                        Tag.TAG_INT)
                || !marker.contains(RingTrackCompatibilityFields.CREATE_VERSION,
                        Tag.TAG_STRING))
            throw conflict("malformed root compatibility marker fields");
        try {
            return new RingTrackCompatibilitySchema(
                    marker.getInt(RingTrackCompatibilityFields.SCHEMA),
                    marker.getInt(RingTrackCompatibilityFields.CIRCUMFERENCE_BLOCKS),
                    marker.getString(RingTrackCompatibilityFields.CREATE_VERSION));
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw conflict("incompatible root compatibility marker", exception);
        }
    }

    private static void validateExactGraphs(
            CompoundTag root, ListTag graphs, RingTrackCompatibilitySchema schema) {
        List<String> dimensions = dimensionPalette(root);
        Set<UuidKey> graphIds = new HashSet<>();
        Set<OwnerKey> allOwners = new HashSet<>();
        for (int graphIndex = 0; graphIndex < graphs.size(); graphIndex++) {
            CompoundTag graph = graphs.getCompound(graphIndex);
            UuidKey graphId = uuid(graph, "Id", "graph " + graphIndex);
            if (!graphIds.add(graphId)) throw conflict("duplicate graph UUID " + graphId);
            validateGraph(graph, graphIndex, dimensions, allOwners, schema);
        }
    }

    private static List<String> dimensionPalette(CompoundTag root) {
        ListTag palette = compoundList(root, "DimensionPalette");
        java.util.ArrayList<String> dimensions = new java.util.ArrayList<>(palette.size());
        Set<String> unique = new HashSet<>();
        for (int index = 0; index < palette.size(); index++) {
            CompoundTag entry = palette.getCompound(index);
            if (!entry.contains("Id", Tag.TAG_STRING))
                throw conflict("DimensionPalette entry " + index + " has no string Id");
            String dimension = entry.getString("Id");
            if (dimension.isBlank() || !unique.add(dimension))
                throw conflict("invalid or duplicate DimensionPalette identity " + dimension);
            dimensions.add(dimension);
        }
        return List.copyOf(dimensions);
    }

    private static void validateGraph(
            CompoundTag graph, int graphIndex, List<String> dimensions,
            Set<OwnerKey> allOwners, RingTrackCompatibilitySchema schema) {
        ListTag nodes = compoundList(graph, "Nodes");
        java.util.ArrayList<OwnerKey> owners = new java.util.ArrayList<>(nodes.size());
        for (int nodeIndex = 0; nodeIndex < nodes.size(); nodeIndex++) {
            CompoundTag node = nodes.getCompound(nodeIndex);
            if (!node.contains("Location", Tag.TAG_COMPOUND))
                throw conflict("graph " + graphIndex + " node " + nodeIndex
                        + " has no compound Location");
            CompoundTag location = node.getCompound("Location");
            if (!location.contains("D", Tag.TAG_INT))
                throw conflict("graph " + graphIndex + " node " + nodeIndex
                        + " has no integer dimension index");
            int dimensionIndex = location.getInt("D");
            if (dimensionIndex < 0 || dimensionIndex >= dimensions.size())
                throw conflict("graph " + graphIndex + " node " + nodeIndex
                        + " has incompatible dimension index " + dimensionIndex);
            if (!location.contains("Pos", Tag.TAG_INT_ARRAY))
                throw conflict("graph " + graphIndex + " node " + nodeIndex
                        + " has no int[3] owner position");
            int[] position = location.getIntArray("Pos");
            if (position.length != 3)
                throw conflict("graph " + graphIndex + " node " + nodeIndex
                        + " has malformed owner position");
            if (location.contains("YO") && !location.contains("YO", Tag.TAG_INT))
                throw conflict("graph " + graphIndex + " node " + nodeIndex
                        + " has malformed Y offset");
            int yOffset = location.getInt("YO");
            String dimension = dimensions.get(dimensionIndex);
            if ("minecraft:the_nether".equals(dimension) && RingNether.forGraph() != null
                    && (position[2] < 0 || position[2] >= 2 * RingNether.forGraph().widthBlocks()))
                throw conflict("graph " + graphIndex + " has noncanonical Nether owner Z2=" + position[2]);
            if (RingNether.periodicId(dimension)
                    && (position[0] < 0 || position[0] >= schema.circumferenceHalfBlocks()))
                throw conflict("graph " + graphIndex + " has noncanonical Overworld owner X2="
                        + position[0]);
            OwnerKey owner = new OwnerKey(
                    dimension, position[0], position[1], position[2], yOffset);
            if (!allOwners.add(owner))
                throw conflict("duplicate canonical physical owner " + owner);
            owners.add(owner);
        }

        Map<DirectedKey, DirectedData> directed = new HashMap<>();
        for (int from = 0; from < nodes.size(); from++) {
            CompoundTag node = nodes.getCompound(from);
            if (!node.contains("Connections")) continue;
            ListTag connections = compoundList(node, "Connections");
            for (int index = 0; index < connections.size(); index++) {
                CompoundTag connection = connections.getCompound(index);
                if (!connection.contains("To", Tag.TAG_INT))
                    throw conflict("graph " + graphIndex + " has malformed connection target");
                int to = connection.getInt("To");
                if (to < 0 || to >= nodes.size())
                    throw conflict("graph " + graphIndex + " has out-of-range connection target");
                if (!connection.contains("EdgeData", Tag.TAG_COMPOUND))
                    throw conflict("graph " + graphIndex + " has malformed EdgeData");
                CompoundTag edge = connection.getCompound("EdgeData");
                if (!edge.contains(RingTrackCompatibilityFields.EDGE_X_WINDING, Tag.TAG_INT))
                    throw conflict("graph " + graphIndex + " directed edge is missing winding");
                int winding = edge.getInt(RingTrackCompatibilityFields.EDGE_X_WINDING);
                if (winding == Integer.MIN_VALUE)
                    throw conflict("graph " + graphIndex + " directed winding is not reversible");
                OwnerKey fromOwner = owners.get(from);
                OwnerKey toOwner = owners.get(to);
                if ((!RingNether.periodicId(fromOwner.dimension())
                                || !RingNether.periodicId(toOwner.dimension()))
                        && winding != 0)
                    throw conflict("graph " + graphIndex
                            + " non-Overworld directed edge has winding " + winding);
                try {
                    Math.addExact((long) toOwner.xHalf() - fromOwner.xHalf(),
                            Math.multiplyExact((long) winding,
                                    schema.circumferenceHalfBlocks()));
                } catch (ArithmeticException overflow) {
                    throw conflict("graph " + graphIndex + " directed winding overflows", overflow);
                }
                boolean curve = false;
                if (edge.contains("Positions")) {
                    validateCurveShape(edge, graphIndex);
                    try {
                        curve = true;
                        if (RingNether.periodicId(fromOwner.dimension())
                                && RingNether.periodicId(toOwner.dimension())) {
                            RingTrackCurveNormalization.Normalized normalized =
                                    RingTrackCurveNormalization.normalize(
                                            curveModel(edge), fromOwner.xHalf() / 2.0,
                                            toOwner.xHalf() / 2.0,
                                            schema.circumferenceBlocks());
                            if (normalized.xWindingLaps() != winding)
                                throw new IllegalStateException(
                                        "curve winding disagrees with canonical owners");
                        }
                    } catch (RuntimeException failure) {
                        throw conflict("graph " + graphIndex + " has malformed curved edge", failure);
                    }
                }
                DirectedKey key = new DirectedKey(from, to);
                if (directed.put(key, new DirectedData(winding, curve, edge.copy())) != null)
                    throw conflict("graph " + graphIndex + " has duplicate directed edge " + key);
            }
        }
        for (Map.Entry<DirectedKey, DirectedData> entry : directed.entrySet()) {
            DirectedKey key = entry.getKey();
            DirectedData value = entry.getValue();
            DirectedData reverse = directed.get(new DirectedKey(key.to(), key.from()));
            if (reverse == null || reverse.winding() != Math.negateExact(value.winding()))
                throw conflict("graph " + graphIndex + " has unpaired directed winding");
            if (value.curve() != reverse.curve())
                throw conflict("graph " + graphIndex + " has unpaired curved edge");
            if (value.curve()) {
                try {
                    if (!RingTrackCurveNbt.reverseEquivalent(
                            immutableCompound(value.tag()),
                            immutableCompound(reverse.tag()),
                            schema.circumferenceBlocks()))
                        throw conflict("graph " + graphIndex
                                + " has inconsistent reverse curve");
                } catch (IllegalArgumentException | ArithmeticException failure) {
                    throw conflict("graph " + graphIndex
                            + " has malformed reverse curve", failure);
                }
            }
        }
    }

    private static RingTrackCurveNormalization.Curve curveModel(CompoundTag edge) {
        ListTag positions = edge.getList("Positions", Tag.TAG_COMPOUND);
        ListTag starts = edge.getList("Starts", Tag.TAG_COMPOUND);
        ListTag axes = edge.getList("Axes", Tag.TAG_COMPOUND);
        ListTag normals = edge.getList("Normals", Tag.TAG_COMPOUND);
        var firstOwner = net.minecraft.nbt.NbtUtils.readBlockPos(
                positions.getCompound(0), "Pos").orElseThrow();
        var secondOwner = net.minecraft.nbt.NbtUtils.readBlockPos(
                positions.getCompound(1), "Pos").orElseThrow();
        Double firstSmoothing = null;
        Double secondSmoothing = null;
        if (edge.contains("Smoothing")) {
            ListTag smoothing = edge.getList("Smoothing", Tag.TAG_COMPOUND);
            firstSmoothing = (double) smoothing.getCompound(0).getInt("Value");
            secondSmoothing = (double) smoothing.getCompound(1).getInt("Value");
        }
        return new RingTrackCurveNormalization.Curve(
                point(starts.getCompound(0)), point(starts.getCompound(1)),
                new RingTrackCurveNormalization.Point(
                        firstOwner.getX(), firstOwner.getY(), firstOwner.getZ()),
                new RingTrackCurveNormalization.Point(
                        secondOwner.getX(), secondOwner.getY(), secondOwner.getZ()),
                point(axes.getCompound(0)), point(axes.getCompound(1)),
                point(normals.getCompound(0)), point(normals.getCompound(1)),
                firstSmoothing, secondSmoothing, edge.getBoolean("Primary"),
                edge.getBoolean("Girder"), edge.getString("Material"));
    }

    private static RingTrackCurveNormalization.Point point(CompoundTag vector) {
        ListTag values = vector.getList("V", Tag.TAG_DOUBLE);
        return new RingTrackCurveNormalization.Point(
                values.getDouble(0), values.getDouble(1), values.getDouble(2));
    }

    private static RingTrackNbt.CompoundValue immutableCompound(CompoundTag source) {
        return (RingTrackNbt.CompoundValue) immutable(source);
    }

    private static RingTrackNbt.Value immutable(Tag source) {
        if (source instanceof ByteTag value) return new RingTrackNbt.ByteValue(value.getAsByte());
        if (source instanceof ShortTag value) return new RingTrackNbt.ShortValue(value.getAsShort());
        if (source instanceof IntTag value) return new RingTrackNbt.IntValue(value.getAsInt());
        if (source instanceof LongTag value) return new RingTrackNbt.LongValue(value.getAsLong());
        if (source instanceof FloatTag value) return new RingTrackNbt.FloatValue(value.getAsFloat());
        if (source instanceof DoubleTag value) return new RingTrackNbt.DoubleValue(value.getAsDouble());
        if (source instanceof ByteArrayTag value)
            return new RingTrackNbt.ByteArrayValue(value.getAsByteArray());
        if (source instanceof StringTag value)
            return new RingTrackNbt.StringValue(value.getAsString());
        if (source instanceof ListTag value) {
            List<RingTrackNbt.Value> children = new ArrayList<>(value.size());
            for (Tag child : value) children.add(immutable(child));
            return new RingTrackNbt.ListValue(value.getElementType(), children);
        }
        if (source instanceof CompoundTag value) {
            Map<String, RingTrackNbt.Value> children = new LinkedHashMap<>();
            for (String key : value.getAllKeys())
                children.put(key, immutable(value.get(key)));
            return new RingTrackNbt.CompoundValue(children);
        }
        if (source instanceof IntArrayTag value)
            return new RingTrackNbt.IntArrayValue(value.getAsIntArray());
        if (source instanceof LongArrayTag value)
            return new RingTrackNbt.LongArrayValue(value.getAsLongArray());
        throw new IllegalArgumentException(
                "unsupported Minecraft NBT tag " + source.getClass().getName());
    }

    private static void validateCurveShape(CompoundTag edge, int graphIndex) {
        Set<String> required = Set.of(
                "Girder", "Primary", "Positions", "Starts", "Axes", "Normals",
                "Material", "Signals", RingTrackCompatibilityFields.EDGE_X_WINDING);
        Set<String> keys = edge.getAllKeys();
        if (!(keys.equals(required)
                || keys.equals(union(required, Set.of("Smoothing")))))
            throw conflict("graph " + graphIndex + " has incomplete or foreign curve fields");
        if (!edge.contains("Girder", Tag.TAG_BYTE) || !edge.contains("Primary", Tag.TAG_BYTE)
                || !edge.contains("Material", Tag.TAG_STRING)
                || !edge.contains("Signals", Tag.TAG_COMPOUND))
            throw conflict("graph " + graphIndex + " has malformed curve scalar fields");
        if ((edge.getByte("Girder") != 0 && edge.getByte("Girder") != 1)
                || (edge.getByte("Primary") != 0 && edge.getByte("Primary") != 1)
                || edge.getString("Material").isBlank())
            throw conflict("graph " + graphIndex + " has invalid curve scalar values");
        ListTag positions = requireCompoundPair(edge, "Positions", graphIndex);
        for (Tag value : positions) {
            CompoundTag position = (CompoundTag) value;
            if (!position.getAllKeys().equals(Set.of("Pos"))
                    || !position.contains("Pos", Tag.TAG_INT_ARRAY)
                    || position.getIntArray("Pos").length != 3)
                throw conflict("graph " + graphIndex + " has malformed curve position");
        }
        for (String field : List.of("Starts", "Axes", "Normals")) {
            ListTag vectors = requireCompoundPair(edge, field, graphIndex);
            for (Tag value : vectors) {
                CompoundTag vector = (CompoundTag) value;
                if (!vector.getAllKeys().equals(Set.of("V"))
                        || !vector.contains("V", Tag.TAG_LIST))
                    throw conflict("graph " + graphIndex + " has malformed curve vector");
                ListTag scalars = vector.getList("V", Tag.TAG_DOUBLE);
                if (scalars.getElementType() != Tag.TAG_DOUBLE || scalars.size() != 3
                        || !Double.isFinite(scalars.getDouble(0))
                        || !Double.isFinite(scalars.getDouble(1))
                        || !Double.isFinite(scalars.getDouble(2)))
                    throw conflict("graph " + graphIndex + " has malformed curve vector");
            }
        }
        if (edge.contains("Smoothing")) {
            ListTag smoothing = requireCompoundPair(edge, "Smoothing", graphIndex);
            for (Tag value : smoothing) {
                CompoundTag handle = (CompoundTag) value;
                if (!handle.getAllKeys().equals(Set.of("Value"))
                        || !handle.contains("Value", Tag.TAG_INT))
                    throw conflict("graph " + graphIndex + " has malformed curve smoothing");
            }
        }
    }

    private static ListTag requireCompoundPair(
            CompoundTag edge, String field, int graphIndex) {
        if (!edge.contains(field, Tag.TAG_LIST))
            throw conflict("graph " + graphIndex + " curve " + field + " is not a list");
        ListTag values = edge.getList(field, Tag.TAG_COMPOUND);
        if (values.size() != 2 || values.getElementType() != Tag.TAG_COMPOUND)
            throw conflict("graph " + graphIndex + " curve " + field + " is not a pair");
        return values;
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        Set<String> result = new HashSet<>(first);
        result.addAll(second);
        return Set.copyOf(result);
    }

    private static ListTag compoundList(CompoundTag owner, String key) {
        Tag value = owner.get(key);
        if (!(value instanceof ListTag list))
            throw conflict(key + " must be a compound list");
        if (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND)
            throw conflict(key + " must contain compounds");
        return list;
    }

    private static UuidKey uuid(CompoundTag owner, String key, String description) {
        if (!owner.contains(key, Tag.TAG_INT_ARRAY))
            throw conflict(description + " has no int[4] UUID");
        int[] values = owner.getIntArray(key);
        if (values.length != 4) throw conflict(description + " has malformed UUID");
        return new UuidKey(values[0], values[1], values[2], values[3]);
    }

    private record UuidKey(int a, int b, int c, int d) { }

    private record OwnerKey(String dimension, int xHalf, int yHalf, int zHalf, int yOffset) { }

    private record DirectedKey(int from, int to) { }

    private record DirectedData(int winding, boolean curve, CompoundTag tag) { }

    private static IllegalStateException conflict(String detail) {
        return new IllegalStateException("RingWorld/Create track save conflict: " + detail);
    }

    private static IllegalStateException conflict(String detail, Throwable cause) {
        return new IllegalStateException("RingWorld/Create track save conflict: " + detail, cause);
    }
}
