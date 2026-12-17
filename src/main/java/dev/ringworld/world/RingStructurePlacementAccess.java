package dev.ringworld.world;

import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;

/** Evaluates the native frequency and exclusion predicates independently of the placement grid. */
public interface RingStructurePlacementAccess {
    boolean ringworld$allowsCandidate(ChunkGeneratorStructureState state, int chunkX, int chunkZ);
}
