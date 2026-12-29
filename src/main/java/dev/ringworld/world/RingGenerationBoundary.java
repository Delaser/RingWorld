package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.function.IntFunction;

/** Boundary operations performed during chunk generation, never live ticks. */
public final class RingGenerationBoundary {
    public static final int RIM_THICKNESS = 5;
    /** Increment when rim placement/material semantics change. */
    public static final int RIM_STYLE_VERSION = 3;

    private RingGenerationBoundary() { }

    /**
     * Exclusive intrinsic Y immediately above the generated rim, clamped to
     * the owning world's vertical extent. Terrain above this bound remains
     * vanilla terrain; rim installation deliberately does not erase it.
     */
    public static int wallTopExclusive(int worldMinY, int worldHeight, int wallHeightBlocks) {
        if (worldHeight <= 0) throw new IllegalArgumentException("world height must be positive");
        if (wallHeightBlocks < 0) throw new IllegalArgumentException("wall height must be non-negative");
        long worldTopExclusive = (long)worldMinY + worldHeight;
        long requestedTopExclusive = (long)worldMinY + wallHeightBlocks;
        return (int)Math.min(requestedTopExclusive, worldTopExclusive);
    }

    public static boolean isExterior(ChunkAccess chunk, RingGeometry geometry) {
        return isExterior(chunk.getPos(), geometry);
    }

    static boolean isExterior(ChunkPos pos, RingGeometry geometry) {
        return geometry != null && !geometry.toroidal()
                && (pos.getMaxBlockZ() < geometry.minWidthZ() || pos.getMinBlockZ() > geometry.maxWidthZ());
    }

    /** Check the registered generator before a subclass can add work after a skipped super call. */
    public static boolean skipExteriorTerrain(ChunkGenerator generator, ChunkAccess chunk) {
        return generator instanceof RingWorldGeneratorAccess access
                && isExterior(chunk.getPos(), access.ringworld$getGeometry());
    }

    /** Removes only cross-chunk feature spillover; noise generation is skipped entirely. */
    public static void clearExterior(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        LevelChunkSection[] sections = chunk.getSections();
        for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
            LevelChunkSection section = sections[sectionIndex];
            if (section.hasOnlyAir()) continue;
            int sectionBottomY = chunk.getMinY() + sectionIndex * 16;
            for (int localY = 0; localY < 16; localY++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    for (int localX = 0; localX < 16; localX++) {
                        if (section.getBlockState(localX, localY, localZ).isAir()) continue;
                        mutable.set(pos.getMinBlockX() + localX, sectionBottomY + localY, pos.getMinBlockZ() + localZ);
                        chunk.removeBlockEntity(mutable);
                        chunk.setBlockState(mutable, Blocks.AIR.defaultBlockState(), 0);
                    }
                }
            }
        }
    }

    /** Installs the finite, breakable rim after features have finished. */
    public static void installRim(ChunkAccess chunk, RingGeometry geometry, int wallHeightBlocks) {
        installRim(chunk, geometry, wallHeightBlocks, RingWallStyle.LEGACY, 0L);
    }

    /** Installs the saved deterministic wall style after features have finished. */
    public static void installRim(ChunkAccess chunk, RingGeometry geometry, int wallHeightBlocks,
                                  RingWallStyle style, long worldSeed) {
        if (wallHeightBlocks <= 0) return;
        ChunkPos pos = chunk.getPos();
        int firstZ = Math.max(pos.getMinBlockZ(), geometry.minWidthZ());
        int lastZ = Math.min(pos.getMaxBlockZ(), geometry.maxWidthZ());
        // Each rim covers a contiguous end of the band. Even the thickest
        // pair is separated by at least 64 blocks, wider than this chunk.
        while (firstZ <= lastZ && rimDepthAtZ(geometry, style, firstZ) < 0) firstZ++;
        if (firstZ > lastZ) return;
        while (rimDepthAtZ(geometry, style, lastZ) < 0) lastZ--;
        int top = wallTopExclusive(chunk.getMinY(), chunk.getHeight(), wallHeightBlocks);
        int circumference = geometry.circumferenceBlocks();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        RimColumn[] columns = new RimColumn[lastZ - firstZ + 1];
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int i = 0; i < columns.length; i++) {
                int depth = rimDepthAtZ(geometry, style, firstZ + i);
                columns[i] = rimColumn(style, x, depth, top, circumference, worldSeed);
            }
            // Keep the original write order, including air above broken bays.
            for (int y = chunk.getMinY(); y < top; y++) {
                for (int i = 0; i < columns.length; i++) {
                    mutable.set(x, y, firstZ + i);
                    chunk.removeBlockEntity(mutable);
                    chunk.setBlockState(mutable, columns[i].block(y), 0);
                }
            }
        }
    }

    record RimColumn(int topExclusive, IntFunction<BlockState> material) {
        BlockState block(int y) {
            return y < topExclusive ? material.apply(y) : Blocks.AIR.defaultBlockState();
        }
    }

    static RimColumn rimColumn(RingWallStyle style, int x, int depth, int top,
                               int circumference, long seed) {
        int collapse = RingWallPattern.topCollapseDepth(style, x, depth, circumference, seed);
        return new RimColumn(top - collapse, materials(style, x, depth, circumference, seed));
    }

    /** Replace only natural bedrock in the lowest layer; do not refill mined blocks. */
    public static void installUnderside(ChunkAccess chunk, RingGeometry geometry,
                                        RingWallStyle style, long seed) {
        var cp = chunk.getPos();
        int y = chunk.getMinY();
        var pos = new BlockPos.MutableBlockPos();
        int firstZ = Math.max(cp.getMinBlockZ(), geometry.minWidthZ());
        int lastZ = Math.min(cp.getMaxBlockZ(), geometry.maxWidthZ());
        for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
            IntFunction<BlockState> material = null;
            for (int z = firstZ; z <= lastZ; z++) {
                pos.set(x, y, z);
                if (!chunk.getBlockState(pos).is(Blocks.BEDROCK)) continue;
                // Fold the wall's vertical pattern across the underside from each rim.
                int patternY = y + Math.min(z - geometry.minWidthZ(), geometry.maxWidthZ() - z);
                if (material == null) material = materials(style, x, 0, geometry.circumferenceBlocks(), seed);
                chunk.setBlockState(pos, material.apply(patternY), 0);
            }
        }
    }

    /** Returns inward rim depth for a band Z, or -1 when it is playable interior. */
    public static int rimDepthAtZ(RingGeometry geometry, RingWallStyle style, int z) {
        int lowDepth = z - geometry.minWidthZ();
        if (lowDepth >= 0 && lowDepth < style.thicknessBlocks()) return lowDepth;
        int highDepth = geometry.maxWidthZ() - z;
        return highDepth >= 0 && highDepth < style.thicknessBlocks() ? highDepth : -1;
    }

    public static boolean isRimMaterial(BlockState state) {
        return state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
                || state.is(Blocks.STONE) || state.is(Blocks.ANDESITE)
                || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.CRACKED_STONE_BRICKS)
                || state.is(Blocks.MOSSY_STONE_BRICKS) || state.is(Blocks.TUFF)
                || state.is(Blocks.SMOOTH_STONE) || state.is(Blocks.POLISHED_DIORITE)
                || state.is(Blocks.QUARTZ_BLOCK) || state.is(Blocks.PRISMARINE_BRICKS)
                || state.is(Blocks.DEEPSLATE_BRICKS) || state.is(Blocks.DEEPSLATE_TILES)
                || state.is(Blocks.POLISHED_BASALT) || state.is(Blocks.TUFF_BRICKS)
                || state.is(Blocks.RAW_COPPER_BLOCK) || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.SEA_LANTERN)
                || state.is(Blocks.CALCITE) || state.is(Blocks.POLISHED_ANDESITE)
                || state.is(Blocks.NETHER_BRICKS) || state.is(Blocks.RED_NETHER_BRICKS)
                || state.is(Blocks.BLACKSTONE) || state.is(Blocks.POLISHED_BLACKSTONE_BRICKS)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.OBSIDIAN)
                || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.GILDED_BLACKSTONE)
                || state.is(Blocks.AMETHYST_BLOCK) || state.is(Blocks.OAK_LOG)
                || state.is(Blocks.SPRUCE_LOG) || state.is(Blocks.DARK_OAK_LOG)
                || state.is(Blocks.OAK_PLANKS) || state.is(Blocks.STRIPPED_SPRUCE_LOG);
    }

    private static IntFunction<BlockState> materials(RingWallStyle style, int x, int depth,
                                                      int circumference, long seed) {
        var rolls = RingWallPattern.materialColumn(style, x, depth, circumference, seed);
        return y -> {
            // Keep rare accents independent of the 0-99 material roll.
            if (style.palette() == RingWallStyle.Palette.INDUSTRIAL
                    && RingWallPattern.rareAccent(style, x, y, depth, circumference, seed, 1)) {
                return Blocks.SEA_LANTERN.defaultBlockState();
            }
            return styledRimBlockForRoll(style, rolls.applyAsInt(y));
        };
    }

    /**
     * Single material-palette source shared by real wall generation and the
     * client Atlas-rim colour derivation.
     */
    public static BlockState styledRimBlockForRoll(
            RingWallStyle style, int roll) {
        if (style == null) throw new IllegalArgumentException("wall style is required");
        if (roll < 0 || roll > 99) {
            throw new IllegalArgumentException("wall material roll must be in [0, 99]");
        }
        return switch (style.palette()) {
            case WEATHERED -> roll < 55 ? Blocks.COBBLESTONE.defaultBlockState()
                    : roll < 80 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                    : roll < 95 ? Blocks.STONE.defaultBlockState()
                    : Blocks.ANDESITE.defaultBlockState();
            case ANCIENT -> roll < 50 ? Blocks.STONE_BRICKS.defaultBlockState()
                    : roll < 72 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                    : roll < 94 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
                    : Blocks.COBBLESTONE.defaultBlockState();
            case NATURAL -> roll < 45 ? Blocks.STONE.defaultBlockState()
                    : roll < 70 ? Blocks.TUFF.defaultBlockState()
                    : roll < 90 ? Blocks.ANDESITE.defaultBlockState()
                    : roll < 98 ? Blocks.COBBLESTONE.defaultBlockState()
                    : Blocks.MOSS_BLOCK.defaultBlockState();
            case ALLOY -> roll < 40 ? Blocks.SMOOTH_STONE.defaultBlockState()
                    : roll < 70 ? Blocks.POLISHED_DIORITE.defaultBlockState()
                    : roll < 95 ? Blocks.QUARTZ_BLOCK.defaultBlockState()
                    : Blocks.PRISMARINE_BRICKS.defaultBlockState();
            case INDUSTRIAL -> roll < 40 ? Blocks.DEEPSLATE_BRICKS.defaultBlockState()
                    : roll < 68 ? Blocks.DEEPSLATE_TILES.defaultBlockState()
                    : roll < 86 ? Blocks.POLISHED_BASALT.defaultBlockState()
                    : roll < 97 ? Blocks.TUFF_BRICKS.defaultBlockState()
                    : Blocks.RAW_COPPER_BLOCK.defaultBlockState();
            case OVERGROWN -> roll < 38 ? Blocks.STONE_BRICKS.defaultBlockState()
                    : roll < 60 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
                    : roll < 78 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                    : roll < 92 ? Blocks.COBBLESTONE.defaultBlockState()
                    : Blocks.MOSS_BLOCK.defaultBlockState();
            case MONOLITH -> roll < 55 ? Blocks.SMOOTH_STONE.defaultBlockState()
                    : roll < 82 ? Blocks.CALCITE.defaultBlockState()
                    : Blocks.POLISHED_ANDESITE.defaultBlockState();
            case NETHER -> roll < 42 ? Blocks.NETHER_BRICKS.defaultBlockState()
                    : roll < 60 ? Blocks.RED_NETHER_BRICKS.defaultBlockState()
                    : roll < 78 ? Blocks.BLACKSTONE.defaultBlockState()
                    : roll < 96 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                    : Blocks.MAGMA_BLOCK.defaultBlockState();
            case OBSIDIAN -> roll < 55 ? Blocks.OBSIDIAN.defaultBlockState()
                    : roll < 72 ? Blocks.CRYING_OBSIDIAN.defaultBlockState()
                    : roll < 90 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                    : roll < 97 ? Blocks.GILDED_BLACKSTONE.defaultBlockState()
                    : Blocks.AMETHYST_BLOCK.defaultBlockState();
            case WOOD -> roll < 30 ? Blocks.OAK_LOG.defaultBlockState()
                    : roll < 54 ? Blocks.SPRUCE_LOG.defaultBlockState()
                    : roll < 72 ? Blocks.DARK_OAK_LOG.defaultBlockState()
                    : roll < 90 ? Blocks.OAK_PLANKS.defaultBlockState()
                    : Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        };
    }

}
