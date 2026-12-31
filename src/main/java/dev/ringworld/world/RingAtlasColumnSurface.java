package dev.ringworld.world;

import java.util.function.IntFunction;

/** Bounded, column-local omission of thin manufactured intervals above actual air. */
public final class RingAtlasColumnSurface {
    public static final int MIN_AIR_GAP = 8;
    public static final int MAX_BUILD_THICKNESS = 64;
    public enum Material { AIR, BUILT, TERRAIN }
    private RingAtlasColumnSurface() { }

    /** Registry fallback after the sampler has checked air, fluids and explicit build tags. */
    public static Material untaggedMaterial(String namespace, String name) {
        if (!"minecraft".equals(namespace)) return Material.TERRAIN;
        boolean built = name.endsWith("_concrete") || name.endsWith("_stained_glass")
                || name.endsWith("_shulker_box")
                || switch (name) {
                    case "barrel", "chest", "trapped_chest", "ender_chest", "shulker_box" -> true;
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
        return built ? Material.BUILT : Material.TERRAIN;
    }

    /**
     * A detached manufactured roof is absent from the stored floor height.
     * Sample every such column for one-block meshes. Natural tops already
     * have a surface, so keep their secondary scan at one per 2x2 footprint.
     */
    public static boolean sampleLayer(int x, int z, int top, int selectedY) {
        return selectedY < top || (x & z & 1) != 0;
    }

    /** Returns a block Y, just like WORLD_SURFACE; never reads below the dimension minimum. */
    public static int select(int top, int minimumY, IntFunction<Material> column) {
        int candidate = top;
        while (candidate >= minimumY && column.apply(candidate) == Material.BUILT) {
            int bottom = candidate;
            while (bottom > minimumY && column.apply(bottom - 1) != Material.AIR) {
                if (candidate - bottom + 2 > MAX_BUILD_THICKNESS) return candidate;
                bottom--;
            }
            if (bottom == minimumY || column.apply(bottom) != Material.BUILT) return candidate;
            int ground = bottom - 1;
            while (ground >= minimumY && column.apply(ground) == Material.AIR) ground--;
            if (ground < minimumY || bottom - ground - 1 < MIN_AIR_GAP) return candidate;
            candidate = ground; // Repeat for stacked detached builds; keep the first terrain surface.
        }
        return candidate;
    }
}
