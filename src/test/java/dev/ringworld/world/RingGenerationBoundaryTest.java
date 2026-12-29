package dev.ringworld.world;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RingGenerationBoundaryTest {
    @Test
    void terrainDispatchSkipsOnlyWholeExteriorRowsOfTheRegisteredOverworld() {
        RingGeometry band = new RingGeometry(128, 2048);
        for (int x : new int[]{-1, 0, 127, 128}) {
            for (int z : new int[]{-8, -5, -4, 0, 3, 4, 7}) {
                assertEquals(z < -4 || z >= 4, RingGenerationBoundary.isExterior(new ChunkPos(x, z), band));
            }
        }
        ChunkPos remote = new ChunkPos(5, -80);
        assertFalse(RingGenerationBoundary.isExterior(remote, null));
        assertFalse(RingGenerationBoundary.isExterior(remote, band.netherTorus()));
        // A 144-block width cuts through the two outer chunk rows.
        RingGeometry partial = new RingGeometry(144, 2048);
        assertFalse(RingGenerationBoundary.isExterior(new ChunkPos(0, -5), partial));
        assertFalse(RingGenerationBoundary.isExterior(new ChunkPos(0, 4), partial));
    }

    @Test
    void defaultWallHeightUsesTheVanillaOverworldBottom() {
        assertEquals(96, RingGenerationBoundary.wallTopExclusive(-64, 384, 160));
    }

    @Test
    void customWallHeightUsesTheSameSharedGenerationBound() {
        assertEquals(128, RingGenerationBoundary.wallTopExclusive(-64, 384, 192));
    }

    @Test
    void wallHeightClampsAtTheWorldTop() {
        assertEquals(320, RingGenerationBoundary.wallTopExclusive(-64, 384, 512));
    }

    @Test
    void invalidCoordinateDomainInputsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> RingGenerationBoundary.wallTopExclusive(-64, 0, 160));
        assertThrows(IllegalArgumentException.class,
                () -> RingGenerationBoundary.wallTopExclusive(-64, -1, 160));
        assertThrows(IllegalArgumentException.class,
                () -> RingGenerationBoundary.wallTopExclusive(-64, 384, -1));
    }

    @Test
    void preparedColumnsMatchIndividualBlocksIncludingBreaksAndLanterns() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int circumference = 2048;
        int top = 96;
        for (var pattern : RingWallStyle.Pattern.values()) {
            for (int thickness : new int[]{1, 5, 32}) {
                var style = RingWallStyle.custom(thickness, RingWallStyle.Palette.INDUSTRIAL, pattern, 84);
                for (int x : new int[]{-1, 0, 23, 971, 2047, 2048}) {
                    for (int depth = 0; depth < thickness; depth++) {
                        long seed = 0x645F4E86L + depth;
                        var column = RingGenerationBoundary.rimColumn(style, x, depth, top, circumference, seed);
                        for (int y = -64; y < top; y++) {
                            var expected = Blocks.AIR.defaultBlockState();
                            if (RingWallPattern.blockPresent(style, x, y, depth, top, circumference, seed)) {
                                int roll = RingWallPattern.materialRoll(style, x, y, depth, circumference, seed);
                                expected = RingWallPattern.rareAccent(style, x, y, depth, circumference, seed, 1)
                                        ? Blocks.SEA_LANTERN.defaultBlockState()
                                        : RingGenerationBoundary.styledRimBlockForRoll(style, roll);
                            }
                            assertEquals(expected, column.block(y));
                        }
                    }
                }
            }
        }
    }
}
