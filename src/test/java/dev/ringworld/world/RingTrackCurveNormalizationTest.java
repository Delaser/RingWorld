package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingTrackCurveNormalization.Curve;
import dev.ringworld.world.RingTrackCurveNormalization.Normalized;
import dev.ringworld.world.RingTrackCurveNormalization.Point;
import java.util.List;
import org.junit.jupiter.api.Test;

class RingTrackCurveNormalizationTest {
    private static final double C = 2_048.0;

    @Test
    void shiftsEveryAbsoluteCurvePointTogetherAcrossPositiveSeam() {
        Curve source = curve(2_045.0, 2_053.0, 2_044.0, 2_054.0);
        Normalized normalized = RingTrackCurveNormalization.normalize(source, 2_045.0, 5.0, C);

        assertEquals(0, normalized.wholeShiftLaps());
        assertEquals(1, normalized.xWindingLaps());
        assertEquals(source, normalized.curve());
        assertEquals(List.of(8.0, 10.0, -1.0), relativeX(source));
        assertEquals(relativeX(source), relativeX(normalized.curve()));
    }

    @Test
    void canonicalizesNegativeChartByOneWholeCurveShiftWithoutChangingShape() {
        Curve source = curve(-3.0, 5.0, -4.0, 6.0);
        Normalized normalized = RingTrackCurveNormalization.normalize(source, 2_045.0, 5.0, C);

        assertEquals(1, normalized.wholeShiftLaps());
        assertEquals(1, normalized.xWindingLaps());
        assertEquals(new Point(2_045.0, 70.0, 9.0), normalized.curve().startFirst());
        assertEquals(new Point(2_053.0, 71.0, 11.0), normalized.curve().startSecond());
        assertEquals(relativeX(source), relativeX(normalized.curve()));
        assertEquals(source.axisFirst(), normalized.curve().axisFirst());
        assertEquals(source.normalSecond(), normalized.curve().normalSecond());
        assertEquals(source.material(), normalized.curve().material());
    }

    @Test
    void secondarySwapsAllPairedFieldsAndFlipsPrimaryOnly() {
        Curve source = curve(1.0, 9.0, 0.0, 10.0);
        Curve secondary = source.secondary();
        assertEquals(source.startSecond(), secondary.startFirst());
        assertEquals(source.blockEntitySecond(), secondary.blockEntityFirst());
        assertEquals(source.axisSecond(), secondary.axisFirst());
        assertEquals(source.normalSecond(), secondary.normalFirst());
        assertEquals(source.smoothingSecond(), secondary.smoothingFirst());
        assertEquals(!source.primary(), secondary.primary());
        assertEquals(source.girder(), secondary.girder());
    }

    @Test
    void rejectsIndependentControlPointWrappingAndNonFiniteInput() {
        Curve independentlyWrapped = curve(2_045.0, 5.0, 2_044.0, 6.0);
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackCurveNormalization.normalize(independentlyWrapped, 2_045.0, 5.0, C));
        assertThrows(IllegalArgumentException.class,
                () -> RingTrackCurveNormalization.normalize(curve(1, 2, 0, 3), 1, 2, Double.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> new Point(Double.POSITIVE_INFINITY, 0, 0));
    }

    private static Curve curve(double first, double second, double beFirst, double beSecond) {
        return new Curve(
                new Point(first, 70, 9), new Point(second, 71, 11),
                new Point(beFirst, 69, 8), new Point(beSecond, 72, 12),
                new Point(1, 0, 0), new Point(-1, 0, 0),
                new Point(0, 1, 0), new Point(0, 1, 0),
                0.25, 0.75, true, true, "create:andesite");
    }

    private static List<Double> relativeX(Curve curve) {
        return List.of(
                curve.startSecond().x() - curve.startFirst().x(),
                curve.blockEntitySecond().x() - curve.blockEntityFirst().x(),
                curve.blockEntityFirst().x() - curve.startFirst().x());
    }
}
