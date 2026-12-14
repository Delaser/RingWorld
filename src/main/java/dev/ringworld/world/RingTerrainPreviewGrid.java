package dev.ringworld.world;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Locale;
import java.util.function.IntBinaryOperator;

/** Chunk-free seed colours for the creation screen and in-world preview. */
final class RingTerrainPreviewGrid {
    private static final int WATER = 0x315C78;
    private static final int GRASS = 0x526B3B;
    private static final int FOREST = 0x3F6136;
    private static final int JUNGLE = 0x315E2B;
    private static final int TAIGA = 0x486052;
    private static final int SWAMP = 0x4B5D3A;
    private static final int SAND = 0xB7A66A;
    private static final int BADLANDS = 0xA45E3B;
    private static final int SAVANNA = 0x7D7B3E;
    private static final int SNOW = 0xD9E3DF;
    private static final int STONE = 0x72736D;
    private static final int MYCELIUM = RingSurfaceLod.VANILLA_MYCELIUM_TOP_RGB;

    private RingTerrainPreviewGrid() { }

    @FunctionalInterface
    interface Biomes<T> {
        T at(int quartX, int quartY, int quartZ);
    }

    @FunctionalInterface
    interface Tint<T> {
        int color(T biome, int x, int z, int height, int seaLevel);
    }

    static RingTerrainPreview generate(long worldHash, RingGeometry geometry, RingTerrainPreviewStage stage,
                                       ChunkGenerator generator, RandomState state,
                                       LevelHeightAccessor height, Biomes<Holder<Biome>> biomes) {
        return sample(worldHash, geometry, stage, generator.getSeaLevel(),
                (x, z) -> generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, state),
                biomes, RingTerrainPreviewGrid::color);
    }

    static <T> RingTerrainPreview sample(long worldHash, RingGeometry geometry, RingTerrainPreviewStage stage,
                                          int seaLevel, IntBinaryOperator heightAt, Biomes<T> biomes, Tint<T> tint) {
        int columns = Math.min(geometry.circumferenceBlocks(), stage.colorColumns());
        int rows = Math.min(geometry.widthBlocks(), stage.colorRows());
        int terrainColumns = Math.min(columns, stage.terrainColumns());
        int terrainRows = Math.min(rows, stage.terrainRows());
        int[] terrainHeights = sampleTerrainHeights(geometry, terrainColumns, terrainRows, heightAt);
        int cells = Math.multiplyExact(columns, rows);
        int[] colors = new int[cells];
        short[] heights = new short[cells];
        int[] xs = new int[columns], terrainX = new int[columns];
        for (int col = 0; col < columns; col++) {
            xs[col] = sampleIndex(col, columns, geometry.circumferenceBlocks());
            terrainX[col] = sampleIndex(col, columns, terrainColumns);
        }
        for (int row = 0; row < rows; row++) {
            checkCancelled();
            int z = geometry.minWidthZ() + sampleIndex(row, rows, geometry.widthBlocks());
            int terrainRow = sampleIndex(row, rows, terrainRows) * terrainColumns;
            int previousX = -1, previousY = 0;
            T biome = null;
            for (int column = 0; column < columns; column++) {
                int x = xs[column];
                int terrainHeight = terrainHeights[terrainRow + terrainX[column]];
                int quartX = Math.floorDiv(x, 4);
                int quartY = Math.floorDiv(Math.max(terrainHeight, seaLevel), 4);
                // Small rings can have up to four neighbouring pixels in
                // the same noise biome. Grass tint still depends on exact X/Z.
                if (quartX != previousX || quartY != previousY) {
                    biome = biomes.at(quartX, quartY, Math.floorDiv(z, 4));
                    previousX = quartX;
                    previousY = quartY;
                }
                int index = row * columns + column;
                colors[index] = tint.color(biome, x, z, terrainHeight, seaLevel);
                heights[index] = (short)Math.max(1, terrainHeight);
            }
        }
        return new RingTerrainPreview(worldHash, columns, rows, colors, heights);
    }

    private static int[] sampleTerrainHeights(RingGeometry geometry, int columns, int rows,
                                               IntBinaryOperator heightAt) {
        int[] heights = new int[Math.multiplyExact(columns, rows)];
        for (int row = 0; row < rows; row++) {
            int z = geometry.minWidthZ() + sampleIndex(row, rows, geometry.widthBlocks());
            for (int column = 0; column < columns; column++) {
                // A full Ultra row can spend a second in the generator.
                if ((column & 15) == 0) checkCancelled();
                int x = sampleIndex(column, columns, geometry.circumferenceBlocks());
                heights[row * columns + column] = heightAt.applyAsInt(x, z);
            }
        }
        return heights;
    }

    private static int color(Holder<Biome> holder, int x, int z,
                             int terrainHeight, int seaLevel) {
        String path = holder.unwrapKey().map(key -> key.identifier().getPath())
                .orElse("").toLowerCase(Locale.ROOT);
        int color;
        if (terrainHeight < seaLevel || holder.is(BiomeTags.IS_RIVER)) {
            color = validColor(holder.value().getWaterColor(), WATER);
        } else if (holder.is(BiomeTags.IS_BEACH)) {
            color = path.contains("snow") ? SNOW : SAND;
        } else if (holder.is(BiomeTags.IS_BADLANDS)) {
            color = BADLANDS;
        } else if (path.contains("mushroom")) {
            color = MYCELIUM;
        } else if (path.contains("snow") || path.contains("frozen")
                || path.contains("ice") || path.contains("grove")) {
            color = SNOW;
        } else if (holder.is(BiomeTags.IS_MOUNTAIN) || path.contains("peak")) {
            color = path.contains("stony") || path.contains("jagged") ? STONE : GRASS;
        } else if (holder.is(BiomeTags.IS_JUNGLE)) {
            color = JUNGLE;
        } else if (holder.is(BiomeTags.IS_TAIGA)) {
            color = TAIGA;
        } else if (holder.is(BiomeTags.IS_FOREST)) {
            color = FOREST;
        } else if (holder.is(BiomeTags.IS_SAVANNA)) {
            color = SAVANNA;
        } else if (path.contains("desert")) {
            color = SAND;
        } else if (path.contains("swamp") || path.contains("mangrove")) {
            color = SWAMP;
        } else {
            color = validColor(holder.value().getGrassColor(x, z), GRASS);
        }
        return color;
    }

    private static int validColor(int color, int fallback) {
        return (color & 0xFFFFFF) == 0 ? fallback : color & 0xFFFFFF;
    }

    private static int sampleIndex(int targetIndex, int targetSize, int sourceSize) {
        return Math.min(sourceSize - 1,
                (int)(((long)targetIndex * 2L + 1L) * sourceSize / (targetSize * 2L)));
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("terrain preview cancelled");
        }
    }
}
