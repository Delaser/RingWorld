package dev.ringworld.server;

import dev.ringworld.world.RingAtlasColumnSurface;
import dev.ringworld.world.RingAtlasDeck;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Shared by initial Atlas capture and dirty-cell recapture. Never loads neighbours. */
final class RingAtlasSurfaceSampler {
    private static final TagKey<Block> TRACKS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("ringworld", "atlas_tracks"));

    private RingAtlasSurfaceSampler() { }

    static int surfaceY(ChunkAccess chunk, int localX, int localZ) {
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
        var position = new BlockPos.MutableBlockPos(chunk.getPos().getMinBlockX() + localX,
                top, chunk.getPos().getMinBlockZ() + localZ);
        return RingAtlasColumnSurface.select(top, chunk.getMinBuildHeight(), y -> {
            position.setY(y);
            return material(chunk.getBlockState(position));
        });
    }

    /** One sample per 2x2 Medium footprint, using only this already loaded chunk. */
    static int layer(ChunkAccess chunk, BlockPos selected) {
        if ((selected.getX() & 1) == 0 || (selected.getZ() & 1) == 0) return 0;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, selected.getX() & 15, selected.getZ() & 15);
        int rise = top - selected.getY();
        if (top < chunk.getMinBuildHeight() || rise > RingAtlasDeck.MAX_RISE) return 0;
        var pos = selected.mutable();
        pos.setY(top);
        var roof = chunk.getBlockState(pos);
        if (!roof.is(BlockTags.LEAVES) && !roof.is(BlockTags.LOGS)
                && material(roof) != RingAtlasColumnSurface.Material.BUILT) return 0;
        if (rise == 0 && material(roof) == RingAtlasColumnSurface.Material.BUILT) {
            // Trace only contiguous constructed blocks. Never extend a support
            // through an air pocket or through the terrain beneath it.
            int depth = 1;
            while (depth <= 128 && top - depth >= chunk.getMinBuildHeight()
                    && material(chunk.getBlockState(pos.setY(top - depth))) == RingAtlasColumnSurface.Material.BUILT)
                depth++;
            if (depth >= 8 && depth <= 128 && top - depth >= chunk.getMinBuildHeight()
                    && !chunk.getBlockState(pos.setY(top - depth)).isAir())
                return RingAtlasDeck.support(depth, trackOnDeck(chunk, selected, top, roof));
        }
        int y = top;
        int minimum = chunk.getMinBuildHeight();
        while (y >= minimum && top - y < 17 && !chunk.getBlockState(pos.setY(y)).isAir()) y--;
        int thickness = top - y;
        if (thickness < 1 || thickness > 16) return 0;
        // A selected lower surface is already known. Do not scan the same
        // air twice, or join across an unrelated stacked intermediate floor.
        if (rise > 0) {
            if (thickness > rise || (rise > 47 && thickness > RingAtlasDeck.MAX_THICKNESS)) return 0;
            int gap = rise - thickness;
            if (gap < 2 || gap > RingAtlasDeck.MAX_GAP) return 0;
            for (; y > selected.getY(); y--)
                if (!chunk.getBlockState(pos.setY(y)).isAir()) return 0;
            int palette = roof.getMapColor(chunk, pos.setY(top)).id;
            boolean track = trackOnDeck(chunk, selected, top, roof);
            return RingAtlasDeck.encode(gap, thickness, palette, track);
        }
        int firstAir = y;
        while (y >= minimum && firstAir - y < 32 && chunk.getBlockState(pos.setY(y)).isAir()) y--;
        int gap = firstAir - y;
        if (y < minimum || gap < 2 || gap > 31) return 0;
        int palette = chunk.getBlockState(pos).getMapColor(chunk, pos).id;
        return gap | ((thickness - 1) << 5) | (palette << 9);
    }

    // Keep a narrow track visible even on the unsampled parity. Every
    // two-by-two footprint lies within one chunk, including X zero.
    private static boolean trackOnDeck(ChunkAccess chunk, BlockPos selected, int top, BlockState roof) {
        if (roof.is(TRACKS)) return true;
        var pos = selected.mutable();
        for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) {
            if ((dx | dz) == 0) continue;
            pos.set(selected.getX() - dx, top + 1, selected.getZ() - dz);
            if (chunk.getBlockState(pos).is(TRACKS)) return true;
        }
        return false;
    }

    /** Cheap invalidation check only: the full scan stays in the queued writer. */
    static boolean hasManufacturedTop(LevelChunk chunk, int localX, int localZ) {
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
        if (top < chunk.getMinBuildHeight()) return false;
        return material(chunk.getBlockState(new BlockPos(chunk.getPos().getMinBlockX() + localX,
                top, chunk.getPos().getMinBlockZ() + localZ))) == RingAtlasColumnSurface.Material.BUILT;
    }

    private static RingAtlasColumnSurface.Material material(BlockState state) {
        if (state.isAir()) return RingAtlasColumnSurface.Material.AIR;
        if (!state.getFluidState().isEmpty()) return RingAtlasColumnSurface.Material.TERRAIN;
        // Positive manufactured-material selection protects natural roofs, vegetation,
        // ores and unknown modded materials. This is deliberately not connectivity analysis.
        if (state.is(TRACKS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOOL)
                || state.is(BlockTags.STONE_BRICKS) || state.is(BlockTags.SLABS)
                || state.is(BlockTags.STAIRS) || state.is(BlockTags.WALLS))
            return RingAtlasColumnSurface.Material.BUILT;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals("minecraft")) return RingAtlasColumnSurface.Material.TERRAIN;
        String name = id.getPath();
        boolean built = name.endsWith("_concrete") || name.endsWith("_stained_glass")
                || switch (name) {
                    case "bricks", "quartz_block", "quartz_pillar", "quartz_bricks",
                         "chiseled_quartz_block", "smooth_quartz", "glass", "tinted_glass",
                         "iron_block", "gold_block", "diamond_block", "emerald_block",
                         "netherite_block", "copper_block", "cut_copper", "sea_lantern",
                         "polished_deepslate", "deepslate_bricks", "deepslate_tiles",
                         "cracked_deepslate_bricks", "cracked_deepslate_tiles", "polished_andesite",
                         "polished_diorite", "polished_granite", "polished_blackstone",
                         "polished_blackstone_bricks", "chiseled_polished_blackstone" -> true;
                    default -> false;
                };
        return built ? RingAtlasColumnSurface.Material.BUILT : RingAtlasColumnSurface.Material.TERRAIN;
    }
}
