package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/** Fill dry aquifer gaps in the carved channel before structures and decoration.
 * Only writes the current protochunk. Existing water and ocean floors survive. */
public final class RingRiverWater {
    private static final int CENTRE_DEPTH = 6;
    private static final double LANE_RADIUS = 2.5;
    private RingRiverWater() {}

    public static boolean inLane(double offset) {
        return Math.abs(offset) <= LANE_RADIUS;
    }

    static boolean centreBed(int dy, double offset) {
        return dy == -CENTRE_DEPTH - 1 && inLane(offset);
    }

    /** Features also spill across chunk edges after the target chunk's own
     * decoration pass. Reserve only the centre lane, including those writes.
     * Only the listed terrain and vegetation blocks are eligible. */
    public static BlockState feature(BlockState state, BlockPos pos, RingMacroTerrain field, int sea) {
        int dy = pos.getY() - sea;
        // A continuous bubble column under the carved water can pull a boat down.
        boolean bed = dy == -CENTRE_DEPTH - 1 && state.is(Blocks.MAGMA_BLOCK);
        // Ruined portal decoration can spread outside its template and
        // seed a second platform or a bubble source above the planned bed.
        boolean spill = dy >= -CENTRE_DEPTH && dy <= 3 && (state.is(Blocks.NETHERRACK) || state.is(Blocks.MAGMA_BLOCK));
        if (!bed && !spill && (dy < -2 || dy > 3)) return state;
        double offset = pos.getZ() - field.riverCenterZ(pos.getX());
        if (!inLane(offset)) {
            if (dy == -1 && Math.abs(offset) <= 9.5 && state.is(Blocks.ICE)
                    && Math.abs(offset) <= field.iceMargin(pos.getX(), offset < 0, field.riverWidth(pos.getX()))) {
                return Blocks.WATER.defaultBlockState();
            }
            return state;
        }
        if (bed) return Blocks.STONE.defaultBlockState();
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

    public static boolean blocksDeepMagma(BlockState state, BlockPos pos, RingMacroTerrain field,
                                          int sea, BlockGetter target) {
        return pos.getY() < sea - CENTRE_DEPTH - 1 && state.is(Blocks.MAGMA_BLOCK)
                && inLane(pos.getZ() - field.riverCenterZ(pos.getX())) && exposedBed(target, pos, sea);
    }

    // The top six blocks are the carved water. Below them, stop at the
    // first cover, flowing water or waterlogged solid in this same chunk.
    static boolean exposedBed(int y, int sea, java.util.function.IntPredicate waterAt) {
        int bed = sea - CENTRE_DEPTH - 1;
        if (y > bed) return false;
        for (int above = y + 1; above <= bed; above++) {
            if (!waterAt.test(above)) return false;
        }
        return true;
    }

    private static boolean exposedBed(BlockGetter target, BlockPos pos, int sea) {
        var above = pos.mutable();
        return exposedBed(pos.getY(), sea, y -> {
            BlockState block = target.getBlockState(above.setY(y));
            return block.is(Blocks.BUBBLE_COLUMN)
                    || (block.is(Blocks.WATER) && block.getFluidState().isSource());
        });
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
                int depth = (int)Math.floor((CENTRE_DEPTH + 0.5) * influence);
                if (depth < 1) continue;
                pos.set(x, sea - depth - 1, z);
                var bed = chunk.getBlockState(pos);
                if (bed.isAir() || (bed.is(Blocks.MAGMA_BLOCK) && centreBed(-depth - 1, z - centre))) {
                    chunk.setBlockState(pos, Blocks.STONE.defaultBlockState(), false);
                }
                trimThinRoof(chunk, pos, x, sea, z);
                // Aquifer barriers and carvers can leave a solid plug in an
                // otherwise negative-density column. Do this before decorations.
                boolean lane = inLane(z - centre);
                for (int y = sea - depth; y < (lane ? sea + 4 : sea); y++) {
                    pos.set(x, y, z);
                    var state = chunk.getBlockState(pos);
                    if (state.is(Blocks.BEDROCK) || state.hasBlockEntity()) continue;
                    if (y < sea) {
                        if (state.isAir() || (lane && state.getFluidState().isEmpty())) {
                            chunk.setBlockState(pos, Blocks.WATER.defaultBlockState(), false);
                        }
                    } else if (!state.isAir()) {
                        chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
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
                    chunk.setBlockState(pos.setY(remove), Blocks.AIR.defaultBlockState(), false);
                }
                return;
            }
            if (!state.is(Blocks.GRASS_BLOCK) && !state.is(Blocks.DIRT)
                    && !state.is(Blocks.PODZOL) && !state.is(Blocks.MYCELIUM)
                    && !state.is(Blocks.COARSE_DIRT)) return;
        }
    }
}
