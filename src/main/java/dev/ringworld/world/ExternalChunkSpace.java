package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;

/** Only an explicit provider may reserve storage outside the active ring or torus. */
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

    /** Resolve both axes in the original frame, before projecting either component. */
    public static boolean ownsPosition(Level world, RingGeometry ring, double x, double z) {
        return owns(world, ring, SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
    }

    public static boolean owns(Level world, RingGeometry ring, int x, int z) {
        Provider active = provider;
        return active != null && world != null && outsideLayout(ring, x, z)
                && active.owns(world, x, z);
    }

    // Ordinary chunks never need a provider query. A neighbouring periodic
    // image is still canonicalised unless the provider owns both coordinates.
    static boolean outsideLayout(RingGeometry ring, int x, int z) {
        if (!ring.toroidal()) return !ring.isInsideWidth(z * 16.0 + 8.0);
        return x < 0 || x >= ring.circumferenceBlocks() / 16 || z < 0 || z >= ring.widthBlocks() / 16;
    }
}
