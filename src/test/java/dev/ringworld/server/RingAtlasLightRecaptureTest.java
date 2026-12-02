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
        var queue = new RingAtlasRecaptureQueue(atlas.columns());
        var cell = new Cell(0, 64);
        Set<Cell> expected = new HashSet<>();
        for (int z = -16; z <= 16; z++) {
            for (int x = -16; x <= 16; x++) {
                int column = x < 0 ? atlas.columns() + x : x;
                int row = cell.row() + z;
                atlas.putCell(column, row, 63, 0x888888);
                if (Math.abs(x) <= radius && Math.abs(z) <= radius) expected.add(new Cell(column, row));
            }
        }
        RingAtlasPregenerationService.enqueueSurfaceRecapture(atlas, queue, cell, EmptyBlockGetter.INSTANCE,
                new BlockPos(0, 63, 0), before.defaultBlockState(), after.defaultBlockState());
        Set<Cell> actual = new HashSet<>();
        while (queue.hasPending()) {
            for (Cell pending : queue.drain(64)) assertTrue(actual.add(pending), pending.toString());
        }
        assertEquals(expected, actual);
    }
}
