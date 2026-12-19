package dev.ringworld.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RingFortressTest {
    @TempDir Path temp;

    @Test void onlyNewStructureEnabledToriReserveAComplex() throws IOException {
        for (boolean torus : new boolean[]{true, false}) {
            for (boolean structures : new boolean[]{true, false}) {
                Path root = Files.createDirectory(temp.resolve(torus + "-" + structures));
                Path path = root.resolve("ringworld-torus-v1");
                RingNether.initialize(path, root.resolve("DIM-1"), torus, structures);
                assertEquals(torus, RingNether.marked(path));
                assertEquals(torus && structures, RingNether.fortressEnabled(path));
                if (torus && structures) {
                    assertEquals("torus-v1", Files.readString(path));
                    assertEquals("fortress-v1", Files.readString(root.resolve("ringworld-fortress-v1")));
                }
            }
        }
    }

    @Test void unmarkedOrPreviouslyGeneratedNetherIsNeverRetrofitted() throws IOException {
        Path path = temp.resolve("ringworld-torus-v1");
        Path nether = Files.createDirectories(temp.resolve("DIM-1/region"));
        Files.writeString(nether.resolve("r.0.0.mca"), "old");
        RingNether.initialize(path, nether.getParent(), true, true);
        assertFalse(RingNether.marked(path));
        Files.writeString(path, "torus-v1");
        assertTrue(RingNether.marked(path));
        assertFalse(RingNether.fortressEnabled(path));
        assertFalse(Files.exists(RingNether.fortressMarker(path)));
    }

    @Test void invalidAndOrphanedPolicyMarkersAreRejected() throws IOException {
        Path path = temp.resolve("ringworld-torus-v1");
        Files.writeString(RingNether.fortressMarker(path), "fortress-v2");
        assertThrows(IllegalStateException.class, () -> RingNether.fortressEnabled(path));
        assertThrows(IllegalStateException.class,
                () -> RingNether.initialize(path, temp.resolve("DIM-1"), true, true));
        assertFalse(Files.exists(path));
    }

    @Test void nativeFortressWinsBeforeTheFirstBastion() {
        var a = new ChunkPos(5, 11);
        var b = new ChunkPos(20, 35);
        var slots = List.of(new RingFortress.Candidate(a, false), new RingFortress.Candidate(b, true));
        assertEquals(b, RingFortress.choose(slots, 20L, pos -> true, (p, s) -> p));
        List<ChunkPos> attempts = new ArrayList<>();
        ChunkPos accepted = RingFortress.choose(slots, 20L, pos -> true, (p, seed) -> {
            attempts.add(p);
            return p.equals(a) ? p : null;
        });
        assertEquals(a, accepted);
        assertEquals(List.of(b, a), attempts);
    }

    @Test void preferVanillaBiomeRejectionBeforeConvertingAViableBastion() {
        var occupied = new ChunkPos(5, 1);
        var rejected = new ChunkPos(102, 2);
        var direct = new ChunkPos(4, 7);
        var slots = List.of(new RingFortress.Candidate(occupied, false),
                new RingFortress.Candidate(rejected, false), new RingFortress.Candidate(direct, true));
        assertEquals(direct, RingFortress.choose(slots, 351L, pos -> fail("unnecessary bastion lookup"),
                (p, s) -> p));
        List<ChunkPos> attempts = new ArrayList<>();
        ChunkPos accepted = RingFortress.choose(slots, 351L, occupied::equals, (p, s) -> {
            attempts.add(p);
            return p.equals(direct) ? null : p;
        });
        assertEquals(rejected, accepted);
        assertEquals(List.of(direct, rejected), attempts);
        attempts.clear();
        accepted = RingFortress.choose(slots, 351L, occupied::equals, (p, s) -> {
            attempts.add(p);
            return p.equals(occupied) ? p : null;
        });
        assertEquals(occupied, accepted);
        assertEquals(List.of(direct, rejected, occupied), attempts);
    }

    @Test void retryIsBoundedAndDeterministicAtTheFirstSlot() {
        var first = new ChunkPos(5, 11);
        var slots = List.of(new RingFortress.Candidate(first, false));
        List<Long> tried = new ArrayList<>();
        Long accepted = RingFortress.choose(slots, 1957L, pos -> true, (p, seed) -> {
            assertEquals(first, p);
            tried.add(seed);
            return seed == 1 ? seed : null;
        });
        assertEquals(1L, accepted.longValue());
        assertEquals(List.of(1957L, 0L, 1L), tried);
        tried.clear();
        assertNull(RingFortress.choose(slots, 1957L, pos -> true, (p, seed) -> { tried.add(seed); return null; }));
        assertEquals(65, tried.size());
        assertEquals(63L, tried.get(64).longValue());
        assertNull(RingFortress.choose(List.of(), 0, pos -> fail(), (p, seed) -> fail()));
    }

    @Test void seed1957SelectsOnlyBastionsAndOrderMatters() {
        int[][] sites = {{5,11},{20,35},{36,2},{37,48},{64,12},{55,30},{95,8},{97,47},{120,8},{109,37}};
        for (var site : sites) {
            var p = new ChunkPos(site[0], site[1]);
            assertFalse(RingFortress.wins(1957, p, 0, 2, 5));
            assertTrue(RingFortress.wins(1957, p, 2, 3, 5));
        }
        assertTrue(RingFortress.wins(-2162056627494116761L, new ChunkPos(66, 2), 0, 2, 5));
    }

    @Test void throneOffsetAndReferenceRadiusUseTheUnwrappedChart() {
        BoundingBox b = new BoundingBox(-6, 50, -9, 0, 57, -1);
        assertEquals(new BlockPos(-3, 55, -6), RingFortress.spawner(b, Direction.NORTH));
        assertEquals(new BlockPos(-3, 55, -4), RingFortress.spawner(b, Direction.SOUTH));
        assertEquals(new BlockPos(-5, 55, -6), RingFortress.spawner(b, Direction.WEST));
        assertEquals(new BlockPos(-1, 55, -6), RingFortress.spawner(b, Direction.EAST));
        var origin = new ChunkPos(0, 0);
        assertTrue(RingFortress.withinReferences(origin, new BlockPos(-128, 55, -1)));
        assertFalse(RingFortress.withinReferences(origin, new BlockPos(-129, 55, 0)));
        assertFalse(RingFortress.withinReferences(origin, new BlockPos(0, 55, 144)));
    }
}
