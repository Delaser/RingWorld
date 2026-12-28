package dev.ringworld.compat.physics;

import dev.ringworld.world.RingGeometry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhysicsPlotAdapterTest {
    public static final class Coordinates {
        public static Coordinates getContainer(Level level) { return new Coordinates(); }
        public boolean inBounds(int x, int z) { return x == 1280064 && z == -77; }
        public boolean inBounds(ChunkPos pos) { throw new AssertionError("prefer the direct API"); }
    }

    public static final class ChunkOnly {
        public static ChunkOnly getContainer(Level level) { return new ChunkOnly(); }
        public boolean inBounds(ChunkPos pos) { return pos.x == -5 && pos.z == 1280064; }
    }

    public static final class NoContainer {
        public static NoContainer getContainer(Level level) { return null; }
        public boolean inBounds(int x, int z) { throw new AssertionError("no level container"); }
    }

    public static final class ChangedBounds {
        public static ChangedBounds getContainer(Level level) { return new ChangedBounds(); }
        public int inBounds(int x, int z) { return 1; }
    }

    public static final class WrongFactory {
        public WrongFactory getContainer(Level level) { return this; }
        public boolean inBounds(int x, int z) { return true; }
    }

    @Test
    void bindsByCapabilityAndPassesOriginalSignedChunkCoordinates() throws Exception {
        var provider = PhysicsPlotAdapter.bindPlots(Coordinates.class);
        assertTrue(provider.owns(null, 1280064, -77));
        assertFalse(provider.owns(null, 64, -77));
        assertFalse(PhysicsPlotAdapter.bindPlots(NoContainer.class).owns(null, 1280064, -77));
    }

    @Test
    void chunkPosFallbackKeepsAxesAndUnits() throws Exception {
        var provider = PhysicsPlotAdapter.bindPlots(ChunkOnly.class);
        assertTrue(provider.owns(null, -5, 1280064));
        assertFalse(provider.owns(null, 1280064, -5));
    }

    @Test
    void incompatibleStorageSignaturesFailDuringBinding() {
        assertThrows(ReflectiveOperationException.class, () -> PhysicsPlotAdapter.bindPlots(ChangedBounds.class));
        assertThrows(ReflectiveOperationException.class, () -> PhysicsPlotAdapter.bindPlots(WrongFactory.class));
    }

    @Test
    void oppositeChartUsesTheEyeBeforeShipRotationAndKeepsTheRangeLimit() {
        RingGeometry ring = new RingGeometry(128, 2048);
        // The player is one block west of a ship at X 0.5 on the server.
        // A 90 degree inverse turn carries that displacement onto plot Z.
        Vec3 eye = new Vec3(2047.5, 158.62, 13.3);
        double x = ring.nearestImageX(eye.x, 0.5);
        assertEquals(-0.5, x);
        assertEquals(2048.5, ring.nearestImageX(0.5, 2047.5));
        assertEquals(511.5, ring.nearestImageX(511.5, 512.5));
        Vec3 local = new Vec3(20481033.5 - (eye.z - 10.5), 128 + (eye.y - 155), 20481032.5 + (x - 0.5));
        AABB block = new AABB(20481030, 128, 20481031, 20481031, 129, 20481032);
        assertTrue(block.distanceToSqr(local) < 36);
        assertTrue(block.move(20, 0, 0).distanceToSqr(local) > 36);
    }

    @Test
    void torusCornerKeepsBothAxesCloseToTheViewer() {
        var torus = new RingGeometry(128, 2048).netherTorus();
        var point = new Vector3d(2047.75, 141.25, 1023.5);
        PhysicsPlotAdapter.placeNear(point, torus, 0.5, 0.25);
        assertEquals(new Vector3d(-0.25, 141.25, -0.5), point);
        PhysicsPlotAdapter.placeNear(point, torus, 2046, 1022);
        assertEquals(new Vector3d(2047.75, 141.25, 1023.5), point);
    }

    @Test
    void projectedSampleIsIdempotentAndLeavesOverworldWidthAlone() {
        var ring = new RingGeometry(128, 2048);
        var point = new Vector3d(0.125, -23.5, 63.5);
        for (int repeat = 0; repeat < 3; repeat++) {
            PhysicsPlotAdapter.placeNear(point, ring, -4096.5, -63.25);
            assertEquals(new Vector3d(-4095.875, -23.5, 63.5), point);
        }
    }
}
