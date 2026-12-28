package dev.ringworld.world;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingTorusTest {
    @Test void invalidNetherChoicesCannotSilentlyChangeTopology() {
        assertTrue(RingWorldConfig.parseNetherTorus("True"));
        assertFalse(RingWorldConfig.parseNetherTorus(" false "));
        assertThrows(IllegalArgumentException.class, () -> RingWorldConfig.parseNetherTorus("off"));
        assertThrows(IllegalArgumentException.class, () -> RingWorldConfig.parseNetherTorus(""));
    }

    @Test void topologyFromAuthoritativeWorldSettings() {
        for (var base : new RingGeometry[]{new RingGeometry(128, 2048), new RingGeometry(256, 16384),
                new RingGeometry(512, 32768), new RingGeometry(416, 2048)}) {
            var nether = base.netherTorus();
            assertTrue(nether.toroidal());
            assertEquals(base.circumferenceBlocks(), nether.circumferenceBlocks());
            assertEquals(8 * base.widthBlocks(), nether.widthBlocks());
            assertThrows(IllegalStateException.class, nether::netherTorus);
        }
    }

    @Test void wrapOnlyAbsoluteArrivalAxesAfterTheExitSearch() {
        var ring = new RingGeometry(128, 2048);
        var source = new Vec3(-9.5, 96, -5.5);
        var arrival = RingTorusPortals.arrival(ring, source, Set.of());
        assertEquals(new Vec3(2038.5, 96, -5.5), arrival);
        assertSame(arrival, RingTorusPortals.arrival(ring, arrival, Set.of()));
        assertSame(source, RingTorusPortals.arrival(ring, source, Set.of(Relative.X)));
        var nether = ring.netherTorus();
        assertEquals(new Vec3(2038.5, 96, 1018.5), RingTorusPortals.arrival(nether, source, Set.of()));
        assertEquals(arrival, RingTorusPortals.arrival(nether, source, Set.of(Relative.Z)));
    }

    @Test void highSourcesOnlyLowerNewNetherCreation() {
        var ring = new RingGeometry(1024, 2048, true);
        for (int y : new int[]{-32, 65, 86, 96, 97, 112, 150, 190, 250}) {
            var frame = new BlockPos(96, y, 16);
            var target = RingTorusPortals.target(ring, frame, true);
            assertEquals(y, target.getY(), "keep the lookup coordinate");
            assertEquals(frame, RingTorusPortals.target(ring, target, false));
            assertEquals(Math.min(y, 96), RingTorusPortals.creationY(target.getY(), 128));
        }
    }

    @Test void naturalSiteHasEightBlocksOfHeadroomAboveCreationPreference() {
        for (int ceiling : new int[]{96, 128, 192}) {
            int aim = RingTorusPortals.creationY(255, ceiling);
            assertTrue(RingTorusPortals.belowRoof(aim + 8, ceiling));
            assertFalse(RingTorusPortals.belowRoof(aim + 9, ceiling));
        }
    }

    @Test void rotateEveryPresetAndPreserveEightfoldLongitude() {
        for (var ring : new RingGeometry[]{new RingGeometry(1024, 2048, true),
                new RingGeometry(2048, 16384, true), new RingGeometry(4096, 32768, true)}) {
            int c = ring.circumferenceBlocks();
            for (int x = -c; x < c * 2; x += 8) {
                var a = new BlockPos(x, 65, -16);
                var b = RingTorusPortals.target(ring, a, true);
                assertEquals(Math.floorMod(x, c) / 8, b.getZ());
                assertEquals(c / 2 + 2, b.getX());
                var back = new BlockPos(Math.floorMod(x, c), 65, -16);
                assertEquals(back, RingTorusPortals.target(ring, b, false));
                assertEquals(back, RingTorusPortals.target(ring, b.offset(-c, 0, ring.widthBlocks()), false));
            }
            for (int z = 0; z < ring.widthBlocks(); z++) {
                var dest = RingTorusPortals.target(ring, new BlockPos(z * 31, 70, z), false);
                assertEquals(z * 8 % c, dest.getX());
                assertTrue(dest.getZ() >= -ring.widthBlocks()/16 && dest.getZ() < ring.widthBlocks()/16);
            }
        }
    }

    @Test void streamOneOwnerAtFourWayCornerAndMoveIncrementally() {
        var g = new RingGeometry(1024, 2048, true);
        var a = new RingChunkFilter(new ChunkPos(127, 63), 10, g);
        var b = new RingChunkFilter(new ChunkPos(0, 0), 10, g);
        var before = new HashSet<ChunkPos>();
        a.forEach(p -> assertTrue(before.add(p)));
        assertTrue(before.contains(new ChunkPos(0, 0)));
        assertTrue(before.stream().allMatch(p -> p.x() >= 0 && p.x() < 128 && p.z() >= 0 && p.z() < 64));
        var after = new HashSet<ChunkPos>();
        b.forEach(after::add);
        var added = new HashSet<ChunkPos>();
        var lost = new HashSet<ChunkPos>();
        RingChunkFilter.forEachChanged(a, b, added::add, lost::add);
        assertFalse(added.contains(new ChunkPos(0, 0)));
        assertEquals(added.size(), lost.size());
        before.removeAll(lost);
        before.addAll(added);
        assertEquals(before, after);
        assertTrue(RingChunkCoordinates.isWithinSimulationDistance(127, 63, 0, 0, 1, g));
    }

    @Test void scheduleAndFindAcrossBothSeams() {
        var n = new RingGeometry(1024, 2048, true);
        var alias = new BlockPos(1082, 39, -1);
        assertEquals(new BlockPos(1082, 39, 1023), RingBlockCoordinates.canonicalBlockPos(alias, n));
        var corner = new BlockPos(-1, 39, -1);
        var owner = RingBlockCoordinates.canonicalBlockPos(corner, n);
        assertEquals(new BlockPos(2047, 39, 1023), owner);
        var topology = new RingTopology(n);
        var query = new net.minecraft.world.phys.AABB(-2, 38, -2, 2, 41, 2);
        var target = new net.minecraft.world.phys.AABB(owner);
        assertEquals(4, topology.entityQueryBoxes(query).size());
        assertTrue(topology.entityQueryBoxes(query).stream().anyMatch(target::intersects));
        assertTrue(topology.projectBoxNear(target, 0, 0).intersects(query));
    }

    @Test void fortressExitBelowPendingLavaAndWrappedAliases() {
        var ring = new RingGeometry(1024, 2048, true);
        var floor = new BlockPos(1040, 57, 75);
        var east = net.minecraft.core.Direction.EAST;
        var flow = new BlockPos(1054, 74, 71);
        assertTrue(RingTorusPortals.couldFlood(ring, floor, east, flow));
        assertTrue(RingTorusPortals.couldFlood(ring, floor, east, flow.offset(-2048, 0, 1024)));
        assertFalse(RingTorusPortals.couldFlood(ring, floor, east, flow.atY(56)));
        assertFalse(RingTorusPortals.couldFlood(ring, floor, east, flow.offset(30, 0, 0)));
        assertTrue(RingTorusPortals.couldFlood(ring, BlockPos.ZERO, net.minecraft.core.Direction.SOUTH,
                new BlockPos(0, 1, 19)));
    }

    @Test void widthIsPeriodicOnlyInNether() {
        var n = new RingGeometry(1024, 2048, true);
        var o = new RingGeometry(128, 2048);
        assertEquals(-0.25, n.nearestImageZ(1023.75, 0));
        assertEquals(0.5, n.deltaZ(1023.75, 0.25));
        assertEquals(1023, n.wrapBlockZ(-1));
        assertEquals(-1, o.wrapBlockZ(-1));
        assertEquals(-1, o.wrapChunkZ(-1));
        assertEquals(-1, n.nearestChunkZ(63, 0));
        assertEquals(63, o.nearestChunkZ(63, 0));
        assertEquals(-64, o.minWidthZ());
    }

    @Test void projectileSearchFindsOneOwnerBeforeClippingInTheLocalImage() {
        var overworld = new RingGeometry(128, 2048);
        var ring = overworld.netherTorus();
        var topology = new RingTopology(ring);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                var origin = new Vec3(ring.wrapX(dx == 0 ? 64 : -dx * 3.5), 70.5,
                        ring.wrapZ(dz == 0 ? 64 : -dz * 3.5));
                var end = origin.add(dx * 8, 0, dz * 8);
                var center = origin.add(dx * 6, 0, dz * 6);
                double x = ring.wrapX(center.x), z = ring.wrapZ(center.z);
                var stored = new net.minecraft.world.phys.AABB(x - .4, 70, z - .4, x + .4, 72, z + .4);
                var search = new net.minecraft.world.phys.AABB(origin, end).inflate(1.0);
                assertTrue(RingTopology.needsEntityImages(search, ring));
                assertSame(stored, topology.canonicalBox(stored));
                assertEquals(1, topology.entityQueryBoxes(search).stream().filter(stored::intersects).count());
                var hitbox = topology.projectBoxNear(stored, origin.x, origin.z);
                assertTrue(hitbox.clip(origin, end).isPresent());
                assertTrue(hitbox.clip(origin.add(0, 3, 0), end.add(0, 3, 0)).isEmpty());
                if (dx == 0) assertFalse(RingTopology.needsEntityImages(search, overworld));
            }
        }
    }
}
