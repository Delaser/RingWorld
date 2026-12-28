package dev.ringworld.world;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingHitboxTest {
    private final RingGeometry ring = new RingGeometry(128, 2048);
    private final RingTopology topology = new RingTopology(ring);

    @Test
    void shotsInBothDirectionsClipTheSameLocalSegmentAsTheInteriorControl() {
        for (int sign : new int[]{-1, 1}) {
            for (int offset : new int[]{0, 26}) {
                Vec3 start = new Vec3(ring.wrapX(offset - sign * 3.5), 155.65, 0.5);
                Vec3 end = start.add(sign * 8, 0, 0);
                double x = ring.wrapX(offset + sign * 2.5);
                AABB stored = new AABB(x - .45, 155, .05, x + .45, 156.4, .95);
                assertEquals(offset != 0, RingTopology.isLocalBox(ring, stored, start.x, start.z));
                assertEquals(offset != 0, stored.clip(start, end).isPresent());
                AABB local = topology.projectBoxNear(stored, start.x, start.z);
                assertEquals(5.55, local.clip(start, end).orElseThrow().distanceTo(start), 1e-8);
                assertFalse(local.move(0, 0, 1).clip(start, end).isPresent());
                assertEquals(x, stored.getCenter().x, 1e-8);
            }
        }
    }

    @Test
    void widthIsFiniteInTheOverworldAndHalfPeriodTiesAreProjected() {
        var box = new AABB(1, 0, 1, 3, 1, 3);
        assertTrue(RingTopology.isLocalBox(ring, box, 2, 1022));
        assertFalse(RingTopology.isLocalBox(ring.netherTorus(), box, 2, 1022));
        assertFalse(RingTopology.isLocalBox(ring, box, 1026, 0));
        assertTrue(RingTopology.isLocalBox(ring, box, Math.nextDown(1026.0), 0));
        assertFalse(RingTopology.isLocalBox(ring.netherTorus(), box, 2, 514));
    }

    @Test
    void bothAxesProjectOnlyOnTheTorus() {
        Vec3 start = new Vec3(2044.5, 65.5, 1020.5);
        Vec3 end = start.add(8, 0, 8);
        AABB target = new AABB(2, 65, 2, 3, 66, 3);
        assertFalse(topology.projectBoxNear(target, start.x, start.z).clip(start, end).isPresent());
        var nether = new RingTopology(ring.netherTorus());
        assertTrue(nether.projectBoxNear(target, start.x, start.z).clip(start, end).isPresent());
    }

    @Test
    void riderAndVehicleUnionStaysLocalWithoutChangingTheStoredVehicle() {
        for (var space : new RingGeometry[]{ring, ring.netherTorus()}) {
            var coords = new RingTopology(space);
            for (int direction : new int[]{-1, 1}) {
                double x = space.wrapX(direction * .25);
                double z = space.wrapZ(direction * .25);
                var rider = new AABB(x - .3, 60, z - .3, x + .3, 62, z + .3);
                double ax = space.wrapX(-direction * .25);
                double az = space.wrapZ(-direction * .25);
                var mount = new AABB(ax - .7, 59, az - .7, ax + .7, 60, az + .7);
                var nearby = coords.projectBoxNear(mount, x, z);
                var pickup = rider.minmax(nearby).inflate(1.0, 0.0, 1.0);
                assertTrue(pickup.getXsize() < 4.0 && pickup.getZsize() < 4.0);
                assertTrue(pickup.contains(x, 60, z));
                assertFalse(pickup.contains(x + direction * 16, 60, z));
                assertEquals(ax, mount.getCenter().x, 1.e-9);
                assertEquals(az, mount.getCenter().z, 1.e-9);
                assertSame(nearby, coords.projectBoxNear(nearby, x, z));
            }
        }
    }

    @Test
    void boxesKeepTheirShapeAcrossMultipleImagesAndNeverWrapOrdinaryWidth() {
        var pos = new AABB(-4096.25, 30, -2048.5, -4095.25, 32, -2047.5);
        var nether = new RingTopology(ring.netherTorus());
        assertEquals(new AABB(-.25, 30, -.5, .75, 32, .5), nether.projectBoxNear(pos, 0, 0));
        assertEquals(new AABB(-.25, 30, -2048.5, .75, 32, -2047.5), topology.projectBoxNear(pos, 0, 0));
    }

    @Test
    void sectionBoxesFollowTheSameAxesAsTheirOwnerAndPreserveWideQueries() {
        var box = new AABB(-.75, 12, -.75, -.25, 16, -.25);
        var torus = ring.netherTorus();
        assertEquals(box.move(2048, 0, 0), RingTopology.storageBox(ring, box));
        var both = RingTopology.storageBox(torus, box);
        assertEquals(box.move(2048, 0, 1024), both);
        assertSame(both, RingTopology.storageBox(torus, both));
        var wide = new AABB(-2048, 10, -1024, 0, 12, 0);
        assertSame(wide, RingTopology.storageBox(torus, wide));
    }

    @Test
    void collisionAndPlacementUseTheShapeLocationEvenWithoutAnActingEntity() {
        var torus = new RingTopology(ring.netherTorus());
        var contact = new AABB(-.38, 70, -.38, -.12, 70.2, -.12);
        var vehicle = new AABB(.05, 69.5, .05, 1, 71, 1).move(-.5, 0, -.5);
        var far = vehicle.move(2048, 0, 1024);
        assertFalse(contact.intersects(far));
        Vec3 center = contact.getCenter();
        assertTrue(contact.intersects(torus.projectBoxNear(far, center.x, center.z)));
        assertFalse(contact.intersects(topology.projectBoxNear(far, center.x, center.z)));
        assertFalse(contact.intersects(torus.projectBoxNear(far.move(0, 2, 0), center.x, center.z)));
    }
}
