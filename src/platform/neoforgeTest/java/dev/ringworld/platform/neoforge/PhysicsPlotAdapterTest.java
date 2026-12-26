package dev.ringworld.platform.neoforge;

import dev.ringworld.world.RingGeometry;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhysicsPlotAdapterTest {
    @Test
    void bothReportedPlotApisAreEnabledWithoutAssumingFutureCompatibility() {
        assertTrue(PhysicsPlotAdapter.supportsVersion("2.0.6"));
        assertTrue(PhysicsPlotAdapter.supportsVersion("2.0.7"));
        assertFalse(PhysicsPlotAdapter.supportsVersion("2.0.5"));
        assertFalse(PhysicsPlotAdapter.supportsVersion("3.0.0"));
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
}
