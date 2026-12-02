package dev.ringworld.server;

import dev.ringworld.world.RingAtlasSurfaceInvalidation.Cell;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasLightRecaptureTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void materialChangeRefreshesOnlyTheEditedSurfaceCell() {
        assertRecaptures(Blocks.STONE, Blocks.DIRT, 0);
    }

    @Test
    void addingOrRemovingEmissionRefreshesBothSidesOfTheSeam() {
        assertRecaptures(Blocks.AIR, Blocks.TORCH, 15);
        assertRecaptures(Blocks.TORCH, Blocks.AIR, 15);
    }

    @Test
    void addingOrRemovingOpacityRefreshesBothSidesOfTheSeam() {
        assertRecaptures(Blocks.GLASS, Blocks.STONE, 15);
        assertRecaptures(Blocks.STONE, Blocks.GLASS, 15);
    }

    private static void assertRecaptures(Block before, Block after, int radius) {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 1L, 1);
        var cell = new Cell(0, 64);
        Set<Cell> expected = new HashSet<>();
        for (int z = -16; z <= 16; z++) {
            for (int x = -16; x <= 16; x++) {
                int column = x < 0 ? atlas.columns() + x : x;
                int row = cell.row() + z;
                atlas.putCell(column, row, 63, 0x888888);
                if (Math.abs(x) + Math.abs(z) <= radius) expected.add(new Cell(column, row));
            }
        }
        assertEquals(radius == 0 ? 1 : 481, expected.size());
        assertQueue(atlas, cell, new BlockPos(0, 63, 0), before, after, expected);
    }

    @Test
    void bothSampleHeightsReachFifteenStepsButNotSixteenAcrossTheSeam() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 1L, 1);
        var cell = new Cell(0, 64);
        atlas.putCell(0, 64, 130, 0x888888); // The edited column must be rescanned even if its old top is far away.
        atlas.putCell(2034, 65, 79, 0x888888); // Above the surface, 14 west and one south.
        atlas.putCell(2034, 63, 80, 0x888888); // In the surface block, 14 west and one north.
        atlas.putCell(14, 65, 78, 0x888888);   // Nearest sampled Y is one lower.
        atlas.putCell(14, 63, 81, 0x888888);   // Nearest sampled Y is one higher.
        assertQueue(atlas, cell, new BlockPos(2048, 79, 0), Blocks.TORCH, Blocks.AIR,
                Set.of(cell, new Cell(2034, 65), new Cell(2034, 63)));
    }

    @Test
    void leafDecayCannotReachTheDistantSampleFromTheFreshWorldTrace() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 1L, 1);
        var cell = new Cell(2001, 5);
        var nearby = new Cell(2015, 6);
        atlas.putCell(cell.column(), cell.row(), 80, 0x888888);
        atlas.putCell(nearby.column(), nearby.row(), 80, 0x888888);
        atlas.putCell(2016, 16, 78, 0x888888); // Sample blocks at (2016, 77/78, -48).
        assertQueue(atlas, cell, new BlockPos(2001, 79, -59), Blocks.BIRCH_LEAVES, Blocks.AIR,
                Set.of(cell, nearby));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 4, 8, 16})
    void coarseCellsUseTheirCaptureBlockAtTheSeamAndFiniteRim(int step) {
        var atlas = new RingTerrainAtlas(new RingGeometry(144, 2048), 1L, step);
        var cell = new Cell(atlas.columns() - 1, 0);
        var edit = new BlockPos(-1, 79, -71);
        Set<Cell> expected = new HashSet<>();
        // Walk physical sample blocks in one continuous image across X=0.
        for (int x = -32 + step / 2; x < 32; x += step) {
            for (int z = -72 + step / 2; z < -40; z += step) {
                int col = (x < 0 ? 2048 + x : x) / step;
                int row = (z + 72) / step;
                var sample = new Cell(col, row);
                int top = sample.equals(cell) ? 128 : 76 + (col + row) % 8;
                atlas.putCell(col, row, top, 0x888888);
                if (sample.equals(cell) || edit.distManhattan(new BlockPos(x, top, z)) <= 15
                        || edit.distManhattan(new BlockPos(x, top - 1, z)) <= 15) expected.add(sample);
            }
        }
        assertQueue(atlas, cell, edit, Blocks.GLASS, Blocks.STONE, expected);
    }

    private static void assertQueue(RingTerrainAtlas atlas, Cell cell, BlockPos position, Block before, Block after,
                                    Set<Cell> expected) {
        var queue = new RingAtlasRecaptureQueue(atlas.columns());
        RingAtlasPregenerationService.enqueueSurfaceRecapture(atlas, queue, cell, EmptyBlockGetter.INSTANCE,
                position, before.defaultBlockState(), after.defaultBlockState());
        Set<Cell> actual = new HashSet<>();
        while (queue.hasPending()) {
            for (Cell pending : queue.drain(64)) assertTrue(actual.add(pending), pending.toString());
        }
        assertEquals(expected.size(), actual.size());
        assertEquals(expected, actual);
    }
}
