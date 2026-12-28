package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.joml.Vector3d;
import java.util.List;

class RingChartShiftTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    @Test void visiblePassengerAndPrivatePacketAnchorUseIndependentSpaces() {
        var anchor = new net.minecraft.world.phys.Vec3(20481031.5, 129, 20481032.5);
        var visible = new net.minecraft.world.phys.Vec3(-0.5, 220, 17.5);
        for (int dx : new int[]{-106496, 106496}) {
            var shift = new RingChartShift(dx, 1024);
            assertSame(anchor, shift.packetBase(anchor, true));
            assertEquals(visible.add(dx, 0, 1024), shift.packetBase(visible, false));
            assertEquals(anchor.add(dx, 0, 1024), shift.packetBase(anchor, false));
        }
    }

    @Test void ordinarySeamsAndNonPeriodicAxesDoNotRebase() {
        assertSame(RingChartShift.NONE, RingChartShift.plan(null, 1e6, 1e6, 17));
        assertSame(RingChartShift.NONE, RingChartShift.plan(RING, 2048.1, 1e6, 17));
        assertSame(RingChartShift.NONE, RingChartShift.plan(RING, -0.1, -1e6, 17));
        assertSame(RingChartShift.NONE, RingChartShift.plan(RING, Double.NaN, 0, 17));
    }

    @Test void bothDirectionsAndEveryVanillaGridKeepTheSameRenderSlots() {
        for (int grid = 5; grid <= 65; grid += 2) {
            for (int period : new int[]{2048, 3072, 16384, 32768}) {
                RingGeometry g = new RingGeometry(128, period).netherTorus();
                for (int sign : new int[]{1, -1}) {
                    double x = sign * 12_345_678.25;
                    double z = -sign * 6_543_210.5;
                    RingChartShift shift = RingChartShift.plan(g, x, z, grid);
                    assertNotEquals(0, shift.dx());
                    assertNotEquals(0, shift.dz());
                    assertEquals(0, shift.chunkX() % grid);
                    assertEquals(0, shift.chunkZ() % grid);
                    assertEquals(g.wrapX(x), g.wrapX(x + shift.dx()));
                    assertEquals(g.wrapZ(z), g.wrapZ(z + shift.dz()));
                    assertSame(RingChartShift.NONE, RingChartShift.plan(g, x + shift.dx(), z + shift.dz(), grid));
                }
            }
        }
    }

    @Test void movingRiderAndObserverKeepSmallDeltasAcrossRepeatedReversals() {
        for (int sign : new int[]{1, -1}) {
            double rider = sign * (34 * 2048 - .125);
            double previous = rider - sign * .25;
            double target = rider + sign * .375;
            double observer = rider - 8;
            assertSame(RingChartShift.NONE, RingChartShift.plan(RING, rider, 0, 17));
            int dx = RingChartShift.plan(RING, target, 0, 17).dx();
            assertEquals(-sign * 34 * 2048, dx);
            assertEquals(sign * .625, (target + dx) - (previous + dx));
            assertEquals(8, (rider + dx) - (observer + dx));
            assertEquals(rider + dx, RING.nearestImageX(RING.wrapX(rider), observer + dx));
            assertSame(RingChartShift.NONE, RingChartShift.plan(RING, previous + dx, 0, 17));
        }
    }

    @Test void spawnUsesTheNearestImageWithoutAFullGridRebase() {
        assertEquals(new RingChartShift(-2048, 0), RingChartShift.forSpawn(RING, 2047.75, 12, 1, -9999));
        assertEquals(new RingChartShift(2048, 0), RingChartShift.forSpawn(RING, 0.125, 12, 2047, 0));
        assertEquals(new RingChartShift(-2048, 1024),
                RingChartShift.forSpawn(RING.netherTorus(), 2040.1, 0.75, -5, 1022));
        assertEquals(new RingChartShift(2048 * 12, 0),
                RingChartShift.forSpawn(RING, -0.5, 0, 2048 * 12 + 6, 0));
    }

    @Test void spawnLeavesAnAlreadyLocalOrInvalidPositionUntouched() {
        assertSame(RingChartShift.NONE, RingChartShift.forSpawn(RING, -0.25, 16, 1, 0));
        assertSame(RingChartShift.NONE, RingChartShift.forSpawn(null, 2047, 0, 1, 0));
        assertSame(RingChartShift.NONE, RingChartShift.forSpawn(RING, 2047, 0, Double.NaN, 0));
        assertSame(RingChartShift.NONE, RingChartShift.forSpawn(RING, 2047, 0, 1e15, 0));
    }

    @Test void rebasePreservesMotionIncludingSharedAndCoincidentPoseSamples() {
        var current = new Vector3d(20, 200, -2);
        var previous = new Vector3d(current);
        var buffered = new Vector3d(19.5, 199, -2.25);
        var history = List.of(current, previous, current, buffered, previous);
        new RingChartShift(106496, -65536).translateHistory(history);
        assertEquals(new Vector3d(106516, 200, -65538), current);
        assertEquals(current, previous);
        assertEquals(new Vector3d(.5, 1, .25), new Vector3d(current).sub(buffered));
        new RingChartShift(-106496, 65536).translateHistory(history);
        assertEquals(new Vector3d(19.5, 199, -2.25), buffered);
        assertEquals(new Vector3d(20, 200, -2), previous);
    }

    @Test void incompleteHistoryCannotPartiallyMoveASample() {
        var sample = new Vector3d(1, 2, 3);
        assertThrows(IllegalArgumentException.class, () -> new RingChartShift(65536, 0)
                .translateHistory(java.util.Arrays.asList(sample, null)));
        assertEquals(new Vector3d(1, 2, 3), sample);
    }

    @Test void variantAnchorFollowsSpawnAndRebaseInBothAxes() {
        var saved = new net.minecraft.core.BlockPos(2047, 85, 1023);
        var local = new RingChartShift(-2048, -1024).anchor(saved);
        assertEquals(new net.minecraft.core.BlockPos(-1, 85, -1), local);
        var moved = new RingChartShift(65536, -65536).anchor(local);
        assertEquals(new net.minecraft.core.BlockPos(65535, 85, -65537), moved);
        assertEquals(local, new RingChartShift(-65536, 65536).anchor(moved));
        assertNull(RingChartShift.NONE.anchor(null));
    }
}
