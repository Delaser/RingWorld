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

    @Test void pickupUnionAndCollisionStayLocalInBothDirectionsAndAtTorusCorners() {
        for (var geometry : new RingGeometry[]{ring, ring.netherTorus()}) {
            var images = new RingTopology(geometry);
            for (int sign : new int[]{-1, 1}) {
                double x = geometry.wrapX(sign * .25);
                double z = geometry.toroidal() ? geometry.wrapZ(sign * .25) : 0;
                var rider = new AABB(x-.3, 180, z-.3, x+.3, 182, z+.3);
                var local = rider.move(-sign*.5, 0, geometry.toroidal() ? -sign*.5 : 0);
                var stored = images.storageBox(local);
                assertFalse(rider.intersects(stored));
                var projected = images.projectBoxNear(stored, x, z);
                assertTrue(rider.intersects(projected));
                var pickup = rider.minmax(projected).inflate(1, 0, 1);
                assertTrue(pickup.getXsize() < 3.11 && pickup.getZsize() < 3.11);
                assertFalse(pickup.contains(33.5, 181, z));
                assertTrue(pickup.contains(x, 181, z));
                assertTrue(images.entityQueryBoxes(pickup).stream().anyMatch(stored::intersects));
                assertEquals(local.getCenter().z, projected.getCenter().z, 1e-8);
                assertEquals(local.getCenter().x, projected.getCenter().x, 1e-8);
            }
        }
    }
}
