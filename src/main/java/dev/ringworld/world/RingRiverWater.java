package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/** Fill dry aquifer gaps in the carved channel before structures and decoration.
 * Only writes the current protochunk. Existing water and ocean floors survive. */
public final class RingRiverWater {
    private RingRiverWater() {}

    /** Features also spill across chunk edges after the target chunk's own
     * decoration pass. Protect the boat lane from these writes.
     * Only surface ice follows the wider, uneven margins. */
    public static BlockState feature(BlockState state, BlockPos pos, RingMacroTerrain field,
                                     int sea, BlockGetter target) {
        int dy = pos.getY() - sea;
        // A magma patch under six source blocks can pull a boat under once
        // fluid ticks resume. Keep deeper caves and the banks unchanged.
        boolean bed = dy <= -7 && state.is(Blocks.MAGMA_BLOCK);
        // Ruined portal decoration can spread outside its template and
        // seed a second platform or a bubble source above the planned bed.
        boolean spill = dy >= -6 && dy <= 3 && (state.is(Blocks.NETHERRACK) || state.is(Blocks.MAGMA_BLOCK));
        if (!bed && !spill && (dy < -2 || dy > 3)) return state;
        double offset = pos.getZ() - field.riverCenterZ(pos.getX());
        if (Math.abs(offset) > 2.5) {
            if (dy == -1 && Math.abs(offset) <= 9.5 && state.is(Blocks.ICE)
                    && Math.abs(offset) <= field.iceMargin(pos.getX(), offset < 0, field.riverWidth(pos.getX()))) {
                return Blocks.WATER.defaultBlockState();
            }
            return state;
        }
        if (bed) {
            // In deep water a column can start well below the carved bed.
            // Check only this vertical column and never edit a covered patch.
            var above = pos.mutable();
            boolean exposed = exposedBed(pos.getY(), sea, y -> {
                var block = target.getBlockState(above.setY(y));
                return block.is(Blocks.BUBBLE_COLUMN)
                        || (block.is(Blocks.WATER) && block.getFluidState().isSource());
            });
            return exposed ? Blocks.STONE.defaultBlockState() : state;
        }
        // Village paths use planks over water and dirt paths on solid
        // ground. Intercept only the crossing at the water surface.
        if (dy == -1 && (state.is(Blocks.DIRT_PATH) || state.is(net.minecraft.tags.BlockTags.PLANKS))) {
            return Blocks.WATER.defaultBlockState();
        }
        if (dy < 0 && state.isAir()) return Blocks.WATER.defaultBlockState();
        if (spill || state.is(Blocks.MOSSY_COBBLESTONE) || state.is(Blocks.SEA_PICKLE)
                || state.is(net.minecraft.tags.BlockTags.CORAL_BLOCKS)
                || state.is(Blocks.DRIPSTONE_BLOCK) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT)
                || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.ICE) || state.is(Blocks.SNOW) || state.is(Blocks.LILY_PAD)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)
                || state.is(Blocks.STONE) || state.is(Blocks.CLAY)
                || state.is(net.minecraft.tags.BlockTags.LEAVES)) {
            return (dy < 0 ? Blocks.WATER : Blocks.AIR).defaultBlockState();
        }
        return state;
    }

    static boolean exposedBed(int y, int sea, java.util.function.IntPredicate waterAt) {
        for (int above = y + 1; above <= sea - 7; above++) {
            if (!waterAt.test(above)) return false;
        }
        return true;
    }

    public static void fill(ChunkAccess chunk, RingMacroTerrain field, int sea) {
        var pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int x = x0; x < x0 + 16; x++) {
            double centre = field.riverCenterZ(x);
            double width = field.riverWidth(x);
            if (centre + width * 2 + 2 < z0 || centre - width * 2 - 2 > z0 + 15) continue;
            for (int z = z0; z < z0 + 16; z++) {
                double influence = RingMacroTerrain.bore(centre, width, z);
                int depth = (int)Math.floor(6.5 * influence);
                if (depth < 1) continue;
                pos.set(x, sea - depth - 1, z);
                boolean lane = Math.abs(z - centre) <= 2.5;
                var bed = chunk.getBlockState(pos);
                if (bed.isAir() || (lane && depth == 6 && bed.is(Blocks.MAGMA_BLOCK))) {
                    chunk.setBlockState(pos, Blocks.STONE.defaultBlockState(), 0);
                }
                trimThinRoof(chunk, pos, x, sea, z);
                // Aquifer barriers and carvers can leave a solid plug in an
                // otherwise negative-density column. Do this before decorations.
                for (int y = sea - depth; y < (lane ? sea + 4 : sea); y++) {
                    pos.set(x, y, z);
                    var state = chunk.getBlockState(pos);
                    if (state.is(Blocks.BEDROCK) || state.hasBlockEntity()) continue;
                    if (y < sea) {
                        if (state.isAir() || (lane && state.getFluidState().isEmpty())) {
                            chunk.setBlockState(pos, Blocks.WATER.defaultBlockState(), 0);
                        }
                    } else if (!state.isAir()) {
                        chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), 0);
                    }
                }
            }
        }
    }

    // The surface builder can put grass on a one-block skin above the
    // arch. Open these shallow cuts before trees and plants take root.
    // Keep rock bridges, deeper soil, structures and buried caves intact.
    private static void trimThinRoof(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int sea, int z) {
        int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, x, z);
        if (top <= sea || top > sea + 13) return;
        for (int y = top; y >= top - 3 && y >= sea; y--) {
            var state = chunk.getBlockState(pos.set(x, y, z));
            if (state.isAir()) {
                for (int remove = y + 1; remove <= top; remove++) {
                    chunk.setBlockState(pos.setY(remove), Blocks.AIR.defaultBlockState(), 0);
                }
                return;
            }
            if (!state.is(Blocks.GRASS_BLOCK) && !state.is(Blocks.DIRT)
                    && !state.is(Blocks.PODZOL) && !state.is(Blocks.MYCELIUM)
                    && !state.is(Blocks.COARSE_DIRT)) return;
        }
    }
}
