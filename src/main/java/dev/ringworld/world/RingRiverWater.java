package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/** Fill dry aquifer gaps in the carved channel before structures and decoration.
 * Only writes the current protochunk. Existing water and ocean floors survive. */
public final class RingRiverWater {
    private static final int CENTRE_DEPTH = 6;
    private static final double LANE_RADIUS = 2.5;
    private RingRiverWater() {}

    static boolean centreBed(int dy, double offset) {
        return dy == -CENTRE_DEPTH - 1 && Math.abs(offset) <= LANE_RADIUS;
    }

    /** Features also spill across chunk edges after the target chunk's own
     * decoration pass. Reserve only the centre lane, including those writes.
     * Only the listed terrain and vegetation blocks are eligible. */
    public static BlockState feature(BlockState state, BlockPos pos, RingMacroTerrain field, int sea) {
        int dy = pos.getY() - sea;
        // An underwater magma feature can add a downward bubble column after
        // the passage has been cleared. Protect only the new channel bed.
        if (dy == -CENTRE_DEPTH - 1 && state.is(Blocks.MAGMA_BLOCK)
                && centreBed(dy, pos.getZ() - field.riverCenterZ(pos.getX()))) {
            return Blocks.STONE.defaultBlockState();
        }
        if (dy < -2 || dy > 3 || Math.abs(pos.getZ() - field.riverCenterZ(pos.getX())) > LANE_RADIUS) return state;
        if (dy < 0 && state.isAir()) return Blocks.WATER.defaultBlockState();
        if (state.is(Blocks.DRIPSTONE_BLOCK) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT)
                || state.is(Blocks.ICE) || state.is(Blocks.SNOW) || state.is(Blocks.LILY_PAD)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)
                || state.is(Blocks.STONE) || state.is(Blocks.CLAY)
                || state.is(net.minecraft.tags.BlockTags.LEAVES)) {
            return (dy < 0 ? Blocks.WATER : Blocks.AIR).defaultBlockState();
        }
        return state;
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
                // Aquifer barriers and carvers can leave a solid plug in an
                // otherwise negative-density column. Do this before decorations.
                boolean lane = Math.abs(z - centre) <= LANE_RADIUS;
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
}
