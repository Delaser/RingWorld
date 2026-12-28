package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RingChartShiftTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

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

    @Test void publicRiderKeepsItsClaimedPacketBaseIncludingFractionalNegativeCoordinates() {
        var codec = new VecDeltaCodec();
        var plot = new Vec3(-28_669_952.125, 128.9125, 12_290_047.875);
        codec.setBase(plot);
        var next = codec.decode(321, -9, 64);
        var owner = ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, String.class);
        for (var shift : new RingChartShift[]{
                RingChartShift.forSpawn(RING, 2047, 0, 0, 0),
                new RingChartShift(106496, -69632), new RingChartShift(-106496, 69632)}) {
            shift.shiftPacketBase(codec, pos -> owner.owns(null, pos.getX() >> 4, pos.getZ() >> 4));
            assertSame(plot, codec.decode(0, 0, 0));
            assertEquals(next, codec.decode(321, -9, 64));
        }
    }

    @Test void publicAndUnclaimedPacketBasesMoveExactlyOnceOnBothAxes() {
        var codec = new VecDeltaCodec();
        var owner = ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, String.class);
        var shift = new RingChartShift(-106496, 69632);
        for (var base : new Vec3[]{new Vec3(2047.125, 71.53, 1023.75),
                new Vec3(-28_669_952.125, 128.9125, 12_290_048.125)}) {
            codec.setBase(base);
            var next = codec.decode(321, -9, 64);
            shift.shiftPacketBase(codec, pos -> owner.owns(null, pos.getX() >> 4, pos.getZ() >> 4));
            assertEquals(base.add(shift.dx(), 0, shift.dz()), codec.decode(0, 0, 0));
            assertEquals(next.add(shift.dx(), 0, shift.dz()), codec.decode(321, -9, 64));
        }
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
