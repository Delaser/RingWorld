package dev.ringworld.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingTorusTest {
    @Test void lightCatchupIsLocalAndExpiresAcrossTickRollover() {
        var ring = new RingGeometry(128, 2048);
        var origin = new ChunkPos(0, 0);
        int start = Integer.MAX_VALUE - 4;
        var watch = new RingChunkFilter.Watch(new RingChunkFilter(origin, 8, ring.netherTorus()), start);
        assertTrue(watch.arrivalLight(origin, start));
        assertTrue(watch.arrivalLight(new ChunkPos(127, 63), start + 19));
        assertFalse(watch.arrivalLight(new ChunkPos(126, 63), start));
        assertFalse(watch.arrivalLight(new ChunkPos(127, 2), start));
        assertFalse(watch.arrivalLight(origin, start + 20));
        assertFalse(watch.arrivalLight(origin, start - 1));
        var surface = new RingChunkFilter.Watch(new RingChunkFilter(origin, 8, ring), start);
        assertTrue(surface.arrivalLight(new ChunkPos(127, 1), start));
        assertFalse(surface.arrivalLight(new ChunkPos(127, 63), start));
    }

    @Test void netherReferencesAreLocalOnlyWhileValidating() {
        var ring = new RingGeometry(128, 2048).netherTorus();
        var owner = new ChunkPos(66, 59);
        var tag = new CompoundTag();
        var refs = new CompoundTag();
        long fortress = ChunkPos.asLong(66, 2);
        long distant = ChunkPos.asLong(66, 4);
        refs.putLongArray("minecraft:fortress", new long[]{fortress, distant});
        tag.put("References", refs);
        var view = RingStructureWindow.referenceView(tag, owner, ring);
        assertNotSame(tag, view);
        assertArrayEquals(new long[]{fortress, distant}, refs.getLongArray("minecraft:fortress"));
        var images = view.getCompound("References").getLongArray("minecraft:fortress");
        assertEquals(7, new ChunkPos(images[0]).getChessboardDistance(owner));
        assertEquals(9, new ChunkPos(images[1]).getChessboardDistance(owner));
        var accepted = new LongOpenHashSet(new long[]{images[0]});
        assertEquals(new LongOpenHashSet(new long[]{fortress}),
                RingStructureWindow.canonicalReferences(accepted, ring));
        assertSame(tag, RingStructureWindow.referenceView(tag, new ChunkPos(66, 3), ring));
        assertSame(tag, RingStructureWindow.referenceView(tag, owner, new RingGeometry(128, 2048)));
    }

    @Test void cornerReferenceRetainsOneOwnerAndTheVanillaDistanceLimit() {
        var ring = new RingGeometry(128, 2048).netherTorus();
        var tag = new CompoundTag();
        var refs = new CompoundTag();
        long start = ChunkPos.asLong(120, 56);
        refs.putLongArray("minecraft:fortress", new long[]{ChunkPos.asLong(-1, -1), start});
        tag.put("References", refs);
        var owner = new ChunkPos(0, 0);
        var view = RingStructureWindow.referenceView(tag, owner, ring);
        long[] images = view.getCompound("References").getLongArray("minecraft:fortress");
        assertEquals(1, images.length);
        long image = images[0];
        assertEquals(ChunkPos.asLong(-8, -8), image);
        assertEquals(8, new ChunkPos(image).getChessboardDistance(owner));
        assertEquals(new LongOpenHashSet(new long[]{start}),
                RingStructureWindow.canonicalReferences(new LongOpenHashSet(new long[]{image, start}), ring));
    }

    @Test void blockOffsetSeedUsesOnlyThePeriodicAxes() {
        var overworld = new RingGeometry(128, 2048);
        var torus = overworld.netherTorus();
        var canonical = new BlockPos(2046, 92, 1022);
        assertSame(canonical, RingBlockCoordinates.canonicalBlockPos(canonical, torus));
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                var image = canonical.offset(i * 2048, 0, j * 1024);
                assertEquals(canonical, RingBlockCoordinates.canonicalBlockPos(image, torus));
                assertEquals(new BlockPos(2046, 92, image.getZ()),
                        RingBlockCoordinates.canonicalBlockPos(image, overworld));
            }
        }
    }

    @Test void newNetherExitsKeepRoofClearanceWithoutMovingLookupCoordinates() {
        var ring = new RingGeometry(128, 2048).netherTorus();
        for (int y : new int[]{64, 96, 97, 112, 150, 190, 250}) {
            var source = new BlockPos(-1, y, 63);
            var lookup = RingTorusPortals.target(ring, source, true);
            assertEquals(y, lookup.getY());
            assertEquals(Math.min(96, y), RingTorusPortals.creationY(lookup.getY(), 128));
            assertEquals(y, RingTorusPortals.target(ring, lookup, false).getY());
        }
        assertTrue(RingTorusPortals.belowRoof(104, 128));
        assertFalse(RingTorusPortals.belowRoof(105, 128));
        assertEquals(32, RingTorusPortals.creationY(70, 64));
        assertTrue(RingTorusPortals.belowRoof(40, 64));
        assertFalse(RingTorusPortals.belowRoof(41, 64));
    }

    @org.junit.jupiter.api.BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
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
        assertTrue(before.stream().allMatch(p -> p.x >= 0 && p.x < 128 && p.z >= 0 && p.z < 64));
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
        assertFalse(RingTorusPortals.couldFlood(ring, floor, east, new BlockPos(flow.getX(), 56, flow.getZ())));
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
}
