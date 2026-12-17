package dev.ringworld.world;

import net.minecraft.world.level.levelgen.NoiseRouter;

/** Seeded density leaves before optional compilation obscures their coordinates. */
public interface RingSeededRouter {
    NoiseRouter ringworld$seededRouter();
}
