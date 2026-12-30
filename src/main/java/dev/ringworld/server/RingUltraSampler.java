package dev.ringworld.server;

import dev.ringworld.world.RingUltraCoverage;
import java.util.IdentityHashMap;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import static dev.ringworld.world.RingUltraCoverage.*;

/** A cursor over one owner-thread chunk or one private, detached disk decode. */
final class RingUltraSampler implements IntUnaryOperator {
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final IdentityHashMap<BlockState, Integer> types = new IdentityHashMap<>();
    private final ChunkAccess chunk;

    RingUltraSampler(ChunkAccess chunk) { this.chunk = chunk; }

    int[] capture() {
        int[] data = new int[CELLS];
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            pos.set(chunk.getPos().getMinBlockX() + x, top, chunk.getPos().getMinBlockZ() + z);
            data[z * 16 + x] = RingUltraCoverage.scan(top, chunk.getMinBuildHeight(), this);
        }
        return data;
    }

    @Override public int applyAsInt(int y) {
        BlockState state = chunk.getBlockState(pos.setY(y));
        return types.computeIfAbsent(state, RingUltraSampler::type);
    }

    private static Integer type(BlockState state) {
        if (state.isAir()) return AIR;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return type(id.getNamespace(), id.getPath());
    }

    static int type(String namespace, String name) {
        if (name.equals("air") || name.equals("void_air") || name.equals("cave_air")) return AIR;
        if (name.endsWith("_leaves")) return LEAVES;
        if (!namespace.equals("minecraft")) return SOLID;
        return switch (name) {
            case "bamboo", "bamboo_sapling", "vine", "glow_lichen", "grass", "short_grass",
                    "tall_grass", "fern", "large_fern", "pink_petals", "wildflowers", "dead_bush",
                    "dandelion", "poppy", "lilac", "sunflower", "leaf_litter", "brown_mushroom",
                    "red_mushroom", "hanging_roots", "tall_dry_grass", "short_dry_grass", "bush",
                    "firefly_bush", "sugar_cane", "rose_bush", "peony", "sweet_berry_bush",
                    "small_dripleaf", "seagrass", "tall_seagrass", "flowering_azalea", "azalea" -> THIN;
            case "snow" -> SNOW;
            case "snow_block", "powder_snow" -> SNOW_BLOCK;
            case "water", "kelp", "kelp_plant" -> WATER;
            default -> SOLID;
        };
    }
}
