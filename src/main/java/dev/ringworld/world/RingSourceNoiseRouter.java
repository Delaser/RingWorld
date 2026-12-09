package dev.ringworld.world;

import net.minecraft.world.level.levelgen.NoiseRouter;

public interface RingSourceNoiseRouter {
    /** Seeded functions with their cache and interpolation nodes intact for coordinate rewriting. */
    NoiseRouter ringworld$seededRouter();
}
