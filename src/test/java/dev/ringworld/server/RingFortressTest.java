package dev.ringworld.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingFortressTest {
    private static final ChunkPos FIRST = new ChunkPos(5, 11);
    private static final ChunkPos SECOND = new ChunkPos(20, 35);

    private static RingFortress.Candidate candidate(ChunkPos site, boolean first) {
        return new RingFortress.Candidate(site, first);
    }

    @Test void usesAnExistingThroneBeforeChangingABastion() {
        var result = RingFortress.choose(List.of(candidate(FIRST, false), candidate(SECOND, true)), 1957L, p -> fail("Bastion lookup was unnecessary"), (pos, seed) -> pos);
        assertEquals(SECOND, result);
    }

    @Test void biomeRejectedBastionAlreadyYieldsAFortress() {
        var actual = new ChunkPos(102, 2);
        var sites = List.of(candidate(new ChunkPos(5, 1), false), candidate(actual, false));
        var result = RingFortress.choose(sites, 351L, p -> !p.equals(actual), (pos, seed) -> {
            assertEquals(actual, pos);
            assertEquals(351L, seed.longValue());
            return pos;
        });
        assertEquals(actual, result);
    }

    @Test void skipsEmptyLayoutsBeforeRetryingSeeds() {
        var visited = new ArrayList<ChunkPos>();
        var winner = RingFortress.choose(List.of(candidate(FIRST, false), candidate(SECOND, false)), 1957L, p -> true, (pos, seed) -> {
            visited.add(pos);
            assertEquals(1957L, seed.longValue());
            return pos.equals(SECOND) ? pos : null;
        });
        assertEquals(SECOND, winner);
        assertEquals(List.of(FIRST, SECOND), visited);
    }

    @Test void retriesOnlyAtOneSiteAndKeepsThePlacement() {
        var winner = RingFortress.choose(List.of(candidate(FIRST, true), candidate(SECOND, false)), 1957L, p -> true,
                (pos, seed) -> seed == 1L ? pos : null);
        assertEquals(FIRST, winner);
    }

    @Test void missingOrExcludedSitesNeverCauseAnUnboundedSearch() {
        var count = new AtomicInteger();
        assertNull(RingFortress.choose(List.of(), 0, p -> fail(), (pos, seed) -> fail()));
        assertNull(RingFortress.choose(List.of(candidate(FIRST, true)), Long.MAX_VALUE, p -> true, (pos, seed) -> {
            count.incrementAndGet();
            return null;
        }));
        assertEquals(65, count.get());
    }

    @Test void fallbackCoversTheSameLayoutsEvenForExtremeSeeds() {
        for (long initial : new long[]{Long.MIN_VALUE, -1, 123, Long.MAX_VALUE}) {
            var attempts = new ArrayList<Long>();
            var site = RingFortress.choose(List.of(candidate(SECOND, false)), initial, p -> true, (pos, seed) -> {
                attempts.add(seed);
                return seed == 63L ? pos : null;
            });
            assertEquals(SECOND, site);
            assertEquals(initial, attempts.getFirst().longValue());
            assertEquals(65, attempts.size());
            for (int i = 0; i < 64; i++) assertEquals(i, attempts.get(i + 1).longValue());
        }
    }

    @Test void throneLocationRespectsThePieceOrientation() {
        var box = new BoundingBox(-12, 50, 23, -4, 57, 31);
        assertEquals(new BlockPos(-9, 55, 26), RingFortress.spawner(box, Direction.NORTH));
        assertEquals(new BlockPos(-9, 55, 28), RingFortress.spawner(box, Direction.SOUTH));
        assertEquals(new BlockPos(-9, 55, 26), RingFortress.spawner(box, Direction.WEST));
        assertEquals(new BlockPos(-7, 55, 26), RingFortress.spawner(box, Direction.EAST));
        assertNull(RingFortress.spawner(box, null));
    }

    @Test void crossSeamReferencesUseTheUnwrappedChartAndIncludeTheEighthChunk() {
        var origin = new ChunkPos(0, 0);
        assertTrue(RingFortress.withinReferences(origin, new BlockPos(-128, 55, 143)));
        assertTrue(RingFortress.withinReferences(origin, new BlockPos(143, 55, -128)));
        assertFalse(RingFortress.withinReferences(origin, new BlockPos(-129, 55, 0)));
        assertFalse(RingFortress.withinReferences(origin, new BlockPos(0, 55, 144)));
    }
}
