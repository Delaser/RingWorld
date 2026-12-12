package dev.ringworld.world;

import dev.ringworld.world.RingTrackNbt.ByteValue;
import dev.ringworld.world.RingTrackNbt.CompoundValue;
import dev.ringworld.world.RingTrackNbt.DoubleValue;
import dev.ringworld.world.RingTrackNbt.IntValue;
import dev.ringworld.world.RingTrackNbt.ListValue;
import dev.ringworld.world.RingTrackNbt.StringValue;
import dev.ringworld.world.RingTrackNbt.Value;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** Exact Create 6.0.8 Bezier EdgeData shape without a Create/Minecraft dependency. */
public final class RingTrackCurveNbt {
    private static final Set<String> REQUIRED = Set.of(
            "Girder", "Primary", "Positions", "Starts", "Axes", "Normals",
            "Material", "Signals", RingTrackCompatibilityFields.EDGE_X_WINDING);

    private RingTrackCurveNbt() { }

    public static boolean isCurve(CompoundValue edgeData) {
        return edgeData.get("Positions") != null;
    }

    public static void validate(CompoundValue edgeData) {
        if (!isCurve(edgeData)) return;
        Set<String> keys = edgeData.values().keySet();
        if (!keys.containsAll(REQUIRED)
                || !(keys.equals(REQUIRED)
                        || keys.equals(union(REQUIRED, Set.of("Smoothing")))))
            throw new IllegalArgumentException("curved EdgeData has an incomplete or foreign shape");
        requireByte(edgeData, "Girder");
        requireByte(edgeData, "Primary");
        requirePair(edgeData, "Positions", RingTrackCurveNbt::validatePosition);
        requirePair(edgeData, "Starts", RingTrackCurveNbt::validateVector);
        requirePair(edgeData, "Axes", RingTrackCurveNbt::validateVector);
        requirePair(edgeData, "Normals", RingTrackCurveNbt::validateVector);
        if (!(edgeData.get("Material") instanceof StringValue material)
                || material.value().isBlank())
            throw new IllegalArgumentException("curved EdgeData Material is malformed");
        if (!(edgeData.get("Signals") instanceof CompoundValue))
            throw new IllegalArgumentException("curved EdgeData Signals is malformed");
        if (edgeData.get("Smoothing") != null)
            requirePair(edgeData, "Smoothing", RingTrackCurveNbt::validateSmoothing);
    }

    public static boolean reverseEquivalent(
            CompoundValue forward, CompoundValue reverse, int circumferenceBlocks) {
        if (circumferenceBlocks <= 0) return false;
        boolean firstCurve = isCurve(forward);
        boolean secondCurve = isCurve(reverse);
        if (firstCurve != secondCurve) return false;
        if (!firstCurve) return geometryOnly(forward).with(
                        RingTrackCompatibilityFields.EDGE_X_WINDING, new IntValue(0))
                .equals(geometryOnly(reverse).with(
                        RingTrackCompatibilityFields.EDGE_X_WINDING, new IntValue(0)));
        validate(forward);
        validate(reverse);
        CompoundValue expected = secondary(forward);
        if (!geometryOnly(expected).without("Starts")
                .equals(geometryOnly(reverse).without("Starts"))) return false;
        ListValue expectedStarts = (ListValue) expected.get("Starts");
        ListValue actualStarts = (ListValue) reverse.get("Starts");
        double shift = vectorX((CompoundValue) actualStarts.values().get(0))
                - vectorX((CompoundValue) expectedStarts.values().get(0));
        double laps = shift / circumferenceBlocks;
        if (!Double.isFinite(laps) || Math.abs(laps - Math.rint(laps)) > 1.0e-10)
            return false;
        return shiftedStarts(expectedStarts, shift).equals(actualStarts);
    }

    public static CompoundValue secondary(CompoundValue edgeData) {
        validate(edgeData);
        LinkedHashMap<String, Value> result = new LinkedHashMap<>(edgeData.values());
        for (String field : List.of("Positions", "Starts", "Axes", "Normals"))
            result.put(field, swapped((ListValue) edgeData.get(field)));
        if (edgeData.get("Smoothing") instanceof ListValue smoothing)
            result.put("Smoothing", swapped(smoothing));
        byte primary = ((ByteValue) edgeData.get("Primary")).value();
        result.put("Primary", new ByteValue((byte) (primary == 0 ? 1 : 0)));
        int winding = ((IntValue) edgeData.get(
                RingTrackCompatibilityFields.EDGE_X_WINDING)).value();
        result.put(RingTrackCompatibilityFields.EDGE_X_WINDING,
                new IntValue(Math.negateExact(winding)));
        return new CompoundValue(result);
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        java.util.HashSet<String> result = new java.util.HashSet<>(first);
        result.addAll(second);
        return Set.copyOf(result);
    }

    private static ListValue swapped(ListValue source) {
        if (source.values().size() != 2)
            throw new IllegalArgumentException("curve pair must contain exactly two values");
        return new ListValue(source.elementType(),
                List.of(source.values().get(1), source.values().get(0)));
    }

    private static CompoundValue geometryOnly(CompoundValue source) {
        return source.without("Signals");
    }

    private static ListValue shiftedStarts(ListValue starts, double shift) {
        return new ListValue(starts.elementType(), starts.values().stream()
                .map(value -> (Value) shiftVectorX((CompoundValue) value, shift)).toList());
    }

    private static CompoundValue shiftVectorX(CompoundValue vector, double shift) {
        ListValue values = (ListValue) vector.get("V");
        DoubleValue x = (DoubleValue) values.values().get(0);
        java.util.ArrayList<Value> shifted = new java.util.ArrayList<>(values.values());
        shifted.set(0, new DoubleValue(x.value() + shift));
        return vector.with("V", new ListValue(values.elementType(), shifted));
    }

    private static double vectorX(CompoundValue vector) {
        return ((DoubleValue) ((ListValue) vector.get("V")).values().get(0)).value();
    }

    private static void requirePair(
            CompoundValue owner, String field,
            java.util.function.Consumer<CompoundValue> validator) {
        if (!(owner.get(field) instanceof ListValue pair)
            || pair.elementType() != 10 || pair.values().size() != 2)
            throw new IllegalArgumentException("curved EdgeData " + field + " is not a pair");
        for (Value value : pair.values()) {
            if (!(value instanceof CompoundValue compound))
                throw new IllegalArgumentException("curved EdgeData " + field + " is malformed");
            validator.accept(compound);
        }
    }

    private static void validatePosition(CompoundValue position) {
        if (!position.values().keySet().equals(Set.of("X", "Y", "Z"))
                || !(position.get("X") instanceof IntValue)
                || !(position.get("Y") instanceof IntValue)
                || !(position.get("Z") instanceof IntValue))
            throw new IllegalArgumentException("curved EdgeData position is malformed");
    }

    private static void validateVector(CompoundValue vector) {
        if (!vector.values().keySet().equals(Set.of("V"))
                || !(vector.get("V") instanceof ListValue values)
                || values.elementType() != 6 || values.values().size() != 3)
            throw new IllegalArgumentException("curved EdgeData vector is malformed");
        for (Value coordinate : values.values()) {
            if (!(coordinate instanceof DoubleValue scalar)
                    || !Double.isFinite(scalar.value()))
                throw new IllegalArgumentException("curved EdgeData vector is non-finite");
        }
    }

    private static void validateSmoothing(CompoundValue smoothing) {
        if (!smoothing.values().keySet().equals(Set.of("Value"))
                || !(smoothing.get("Value") instanceof IntValue))
            throw new IllegalArgumentException("curved EdgeData smoothing is malformed");
    }

    private static void requireByte(CompoundValue owner, String field) {
        if (!(owner.get(field) instanceof ByteValue value)
                || (value.value() != 0 && value.value() != 1))
            throw new IllegalArgumentException("curved EdgeData " + field + " is malformed");
    }
}
