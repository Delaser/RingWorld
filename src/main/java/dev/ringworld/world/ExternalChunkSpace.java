package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Only an explicit provider may reserve storage outside the finite Overworld. */
public final class ExternalChunkSpace {
    private ExternalChunkSpace() {}

    public interface Provider {
        boolean owns(Level world, int x, int z);
    }

    private static volatile Provider provider;

    public static void register(Provider owner) {
        provider = owner;
    }

    /** Block packets and reach must use the same ownership decision as chunk lookup. */
    public static boolean owns(Level world, RingGeometry ring, BlockPos pos) {
        return owns(world, ring, pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean owns(Level world, RingGeometry ring, int x, int z) {
        Provider active = provider;
        return active != null && world != null && !ring.toroidal() && !ring.isInsideWidth(z * 16.0 + 8.0)
                && active.owns(world, x, z);
    }
}
