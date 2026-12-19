package dev.ringworld.server;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Call the target game's fortress generator, retaining its biome predicate. */
final class RingFortressLayout {
    private RingFortressLayout() {}

    static StructureStart generate(ServerLevel level, Holder<Structure> fortress, ChunkPos pos, long seed) {
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        var random = source.randomState();
        return fortress.value().generate(fortress, level.dimension(), level.registryAccess(), generator,
                generator.getBiomeSource(), dev.ringworld.world.RingClimateSampler.create(random), random,
                level.getStructureTemplateManager(), seed, pos, 0, level, fortress.value().biomes()::contains);
    }

    static boolean allowsBastion(ServerLevel level, Structure bastion, ChunkPos pos, long seed) {
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        var random = source.randomState();
        var context = new Structure.GenerationContext(level.registryAccess(), generator,
                generator.getBiomeSource(), dev.ringworld.world.RingClimateSampler.create(random), random,
                level.getStructureTemplateManager(), seed, pos, level, bastion.biomes()::contains);
        return bastion.findValidGenerationPoint(context).isPresent();
    }

    static void install(StructureManager manager, ChunkAccess chunk, StructureStart start) {
        manager.setStartForStructure(start.getStructure(), start, chunk);
    }
}
