package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RingBlockCoordinatesTest {
    private static final RingGeometry GEOMETRY = new RingGeometry(256, 2_048);

    @Test
    void canonicalizesSeamAliasesAndMultipleLaps() {
        assertEquals(0, RingBlockCoordinates.canonicalBlockX(2_048, GEOMETRY));
        assertEquals(2_047, RingBlockCoordinates.canonicalBlockX(-1, GEOMETRY));
        assertEquals(17, RingBlockCoordinates.canonicalBlockX(17 + 2_048 * 100, GEOMETRY));
        assertEquals(17, RingBlockCoordinates.canonicalBlockX(17 - 2_048 * 100, GEOMETRY));
    }

    @Test
    void selectsNearestImagesAcrossTheSeamInBothDirections() {
        assertEquals(2_048, RingBlockCoordinates.nearestImageBlockX(0, 2_047.0, GEOMETRY));
        assertEquals(-1, RingBlockCoordinates.nearestImageBlockX(2_047, 0.0, GEOMETRY));
        assertEquals(4_096, RingBlockCoordinates.nearestImageBlockX(0, 4_095.0, GEOMETRY));
        assertEquals(-2_049, RingBlockCoordinates.nearestImageBlockX(2_047, -2_048.0, GEOMETRY));
    }

    @Test
    void canonicalizesAliasesBeforeSelectingAnImage() {
        assertEquals(2_048,
                RingBlockCoordinates.nearestImageBlockX(2_048 * 20, 2_047.0, GEOMETRY));
        assertEquals(-1,
                RingBlockCoordinates.nearestImageBlockX(-1 - 2_048 * 20, 0.0, GEOMETRY));
    }

    @Test
    void exactHalfCircumferenceTiesSelectTheEvenLap() {
        assertEquals(0, RingBlockCoordinates.nearestImageBlockX(0, 1_024.0, GEOMETRY));
        assertEquals(4_096, RingBlockCoordinates.nearestImageBlockX(0, 3_072.0, GEOMETRY));
        assertEquals(0, RingBlockCoordinates.nearestImageBlockX(0, -1_024.0, GEOMETRY));
        assertEquals(-4_096, RingBlockCoordinates.nearestImageBlockX(0, -3_072.0, GEOMETRY));
    }

    @Test
    void blockPositionOperationsPreserveYAndZ() {
        BlockPos canonical = RingBlockCoordinates.canonicalBlockPos(
                new BlockPos(-1, 73, -29), GEOMETRY);
        BlockPos image = RingBlockCoordinates.nearestImageBlockPos(
                new BlockPos(2_047, 73, -29), 0.0, GEOMETRY);

        assertEquals(new BlockPos(2_047, 73, -29), canonical);
        assertEquals(new BlockPos(-1, 73, -29), image);
    }

    @Test
    void relativeTargetsUseTheOwnersChartWithoutChangingReach() {
        BlockPos low = new BlockPos(0, 144, -2);
        BlockPos high = new BlockPos(2047, 144, 2);
        // Incoming picks can be in a different presentation lap from the server's owner.
        BlockPos west = RingBlockCoordinates.nearestImageBlockPos(new BlockPos(2046, 144, -3), low.getX(), GEOMETRY);
        BlockPos east = RingBlockCoordinates.nearestImageBlockPos(new BlockPos(1, 144, 3), high.getX(), GEOMETRY);
        assertEquals(new BlockPos(-2, 0, -1), west.subtract(low));
        assertEquals(new BlockPos(2, 0, 1), east.subtract(high));
        assertEquals(east, RingBlockCoordinates.nearestImageBlockPos(new BlockPos(-2047, 144, 3), high.getX(), GEOMETRY));
        BlockPos distant = RingBlockCoordinates.nearestImageBlockPos(new BlockPos(31, 144, 2), high.getX(), GEOMETRY);
        assertEquals(32, distant.getX() - high.getX());
    }

    @Test
    void consecutiveSamplesKeepSubBlockTravelDirection() {
        var torus = GEOMETRY.netherTorus();
        for (int direction : new int[]{-1, 1}) {
            double previous = direction > 0 ? 2_047.9375 : 0.0625;
            double current = 2_048 - previous;
            assertEquals(direction * 0.125, GEOMETRY.nearestImageX(current, previous) - previous);
            assertEquals(direction * 0.125, torus.nearestImageZ(current, previous) - previous);
            assertEquals(current, GEOMETRY.nearestImageZ(current, previous));
        }
    }

    @Test
    void relativeOffsetsPreserveDirectionAndHeight() {
        for (int direction : new int[]{-1, 1}) {
            for (int span : new int[]{1, 9}) {
                int dx = direction * (span - 2_048);
                BlockPos raw = new BlockPos(dx, -3, -dx);
                assertEquals(new BlockPos(direction * span, -3, -dx),
                        RingBlockCoordinates.nearestImageBlockPos(raw, 0, 0, GEOMETRY));
                assertEquals(new BlockPos(direction * span, -3, -direction * span),
                        RingBlockCoordinates.nearestImageBlockPos(raw, 0, 0, GEOMETRY.netherTorus()));
            }
        }
        BlockPos nearby = new BlockPos(-9, 5, 1);
        assertSame(nearby, RingBlockCoordinates.nearestImageBlockPos(nearby, 0, 0, GEOMETRY.netherTorus()));
    }

    @Test
    void unchangedPositionsRetainIdentity() {
        BlockPos position = new BlockPos(24, 80, 7);

        assertSame(position, RingBlockCoordinates.canonicalBlockPos(position, GEOMETRY));
        assertSame(position, RingBlockCoordinates.nearestImageBlockPos(position, 30.0, GEOMETRY));
    }

    @Test
    void changedPositionsDoNotMutateTheirInput() {
        BlockPos input = new BlockPos(-1, 91, 12);
        BlockPos result = RingBlockCoordinates.canonicalBlockPos(input, GEOMETRY);

        assertNotSame(input, result);
        assertEquals(new BlockPos(-1, 91, 12), input);
        assertEquals(new BlockPos(2_047, 91, 12), result);
    }

    @Test
    void rejectsNonFiniteAndOutOfRangePresentationImages() {
        assertThrows(IllegalArgumentException.class,
                () -> RingBlockCoordinates.nearestImageBlockX(0, Double.NaN, GEOMETRY));
        assertThrows(IllegalArgumentException.class,
                () -> RingBlockCoordinates.nearestImageBlockX(0, Double.POSITIVE_INFINITY, GEOMETRY));
        assertThrows(IllegalArgumentException.class,
                () -> RingBlockCoordinates.nearestImageBlockX(0, Integer.MAX_VALUE, GEOMETRY));
        assertThrows(IllegalArgumentException.class,
                () -> RingBlockCoordinates.nearestImageBlockX(2_047, Integer.MIN_VALUE, GEOMETRY));
    }
}
