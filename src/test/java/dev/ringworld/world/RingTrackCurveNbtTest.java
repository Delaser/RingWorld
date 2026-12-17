package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ringworld.world.RingTrackNbt.ByteValue;
import dev.ringworld.world.RingTrackNbt.CompoundValue;
import dev.ringworld.world.RingTrackNbt.DoubleValue;
import dev.ringworld.world.RingTrackNbt.IntArrayValue;
import dev.ringworld.world.RingTrackNbt.IntValue;
import dev.ringworld.world.RingTrackNbt.ListValue;
import dev.ringworld.world.RingTrackNbt.StringValue;
import dev.ringworld.world.RingTrackNbt.Value;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class RingTrackCurveNbtTest {
    @Test
    void exactNativeBezierShapeAndSecondaryAreDeterministic() {
        CompoundValue forward = curve(false, 1);
        CompoundValue reverse = curve(true, -1);
        RingTrackCurveNbt.validate(forward);
        RingTrackCurveNbt.validate(reverse);
        assertEquals(reverse, RingTrackCurveNbt.secondary(forward));
        assertTrue(RingTrackCurveNbt.reverseEquivalent(forward, reverse, 2_048));
        assertTrue(RingTrackCurveNbt.reverseEquivalent(reverse, forward, 2_048));
    }

    @Test
    void reverseAllowsOneWholeCurveImageShiftAndDirectedSignals() {
        CompoundValue forward = curve(false, 1).with("Signals",
                compound("ForwardOnly", new IntValue(4)));
        CompoundValue reverse = shiftStarts(curve(true, -1).with("Signals",
                compound("ReverseOnly", new IntValue(9))), -2_048);
        assertTrue(RingTrackCurveNbt.reverseEquivalent(forward, reverse, 2_048));
        assertTrue(RingTrackCurveNbt.reverseEquivalent(reverse, forward, 2_048));
        assertFalse(RingTrackCurveNbt.reverseEquivalent(
                forward, shiftStarts(reverse, 0.25), 2_048));
    }

    @Test
    void malformedPartialAndNonfiniteCurvesFailClosed() {
        CompoundValue source = curve(false, 1);
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackCurveNbt.validate(source.without("Axes")));
        ListValue starts = (ListValue) source.get("Starts");
        CompoundValue first = compound("V", new ListValue((byte) 6,
                List.of(new DoubleValue(Double.NaN), new DoubleValue(120),
                        new DoubleValue(.5))));
        CompoundValue malformed = source.with("Starts", new ListValue((byte) 10,
                List.of(first, starts.values().get(1))));
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackCurveNbt.validate(malformed));
    }

    @Test
    void straightAndCurveOrWrongReverseNeverCompareEquivalent() {
        CompoundValue curve = curve(false, 1);
        CompoundValue straight = compound(
                "Material", new StringValue("create:andesite"),
                "Signals", new CompoundValue(java.util.Map.of()),
                RingTrackCompatibilityFields.EDGE_X_WINDING, new IntValue(-1));
        assertFalse(RingTrackCurveNbt.reverseEquivalent(curve, straight, 2_048));
        assertFalse(RingTrackCurveNbt.reverseEquivalent(curve, curve(true, 0), 2_048));
    }

    private static CompoundValue curve(boolean reverse, int winding) {
        int firstX = reverse ? 2 : 2_046;
        int secondX = reverse ? 2_046 : 2;
        double firstStart = reverse ? 1_025.0 : 1_023.0;
        double secondStart = reverse ? 1_023.0 : 1_025.0;
        return compound(
                "Girder", new ByteValue((byte) 0),
                "Primary", new ByteValue((byte) (reverse ? 0 : 1)),
                "Positions", pair(position(firstX), position(secondX)),
                "Starts", pair(vector(firstStart, 120, 0.5),
                        vector(secondStart, 120, 0.5)),
                "Axes", pair(vector(reverse ? -1 : 1, 0, 0),
                        vector(reverse ? 1 : -1, 0, 0)),
                "Normals", pair(vector(0, 1, 0), vector(0, 1, 0)),
                "Material", new StringValue("create:andesite"),
                "Signals", new CompoundValue(java.util.Map.of()),
                RingTrackCompatibilityFields.EDGE_X_WINDING, new IntValue(winding));
    }

    private static CompoundValue position(int x) {
        return compound("X", new IntValue(x), "Y", new IntValue(120), "Z", new IntValue(0));
    }

    private static CompoundValue vector(double x, double y, double z) {
        return compound("V", new ListValue((byte) 6,
                List.of(new DoubleValue(x), new DoubleValue(y), new DoubleValue(z))));
    }

    private static ListValue pair(Value first, Value second) {
        return new ListValue(first.type(), List.of(first, second));
    }

    private static CompoundValue shiftStarts(CompoundValue source, double shift) {
        ListValue starts = (ListValue) source.get("Starts");
        return source.with("Starts", new ListValue(starts.elementType(), starts.values().stream()
                .map(value -> {
                    CompoundValue vector = (CompoundValue) value;
                    ListValue coordinates = (ListValue) vector.get("V");
                    java.util.ArrayList<Value> shifted = new java.util.ArrayList<>(
                            coordinates.values());
                    DoubleValue x = (DoubleValue) shifted.get(0);
                    shifted.set(0, new DoubleValue(x.value() + shift));
                    return (Value) vector.with("V",
                            new ListValue(coordinates.elementType(), shifted));
                }).toList()));
    }

    private static CompoundValue compound(Object... entries) {
        LinkedHashMap<String, Value> values = new LinkedHashMap<>();
        for (int index = 0; index < entries.length; index += 2)
            values.put((String) entries[index], (Value) entries[index + 1]);
        return new CompoundValue(values);
    }
}
