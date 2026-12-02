package dev.ringworld.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingAtlasLightRecaptureTest {
    @BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void underwaterGrowthRefreshesTheChangedSurfaceOnly() {
        assertEquals(0, radius(Blocks.KELP.defaultBlockState(), Blocks.KELP_PLANT.defaultBlockState()));
    }

    @Test
    void addingRemovingOrObstructingBlockLightRefreshesNeighbours() {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState torch = Blocks.TORCH.defaultBlockState();
        assertEquals(15, radius(air, torch));
        assertEquals(15, radius(torch, air));
        assertEquals(15, radius(Blocks.GLASS.defaultBlockState(), Blocks.STONE.defaultBlockState()));
        assertEquals(15, radius(null, air));
    }

    private static int radius(BlockState previous, BlockState updated) {
        return RingAtlasPregenerationService.lightRecaptureRadius(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, previous, updated);
    }
}
