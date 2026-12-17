package dev.ringworld.world;

import net.minecraft.world.level.levelgen.RandomState;

public interface RingNetherGenerator {
    void ringworld$wrapNether(RandomState state, RingGeometry geometry, long seed);
}
