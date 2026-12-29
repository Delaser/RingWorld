package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.ringworld.world.RingGenerationBoundary;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the vanilla status step, but skip generator overrides that decorate exterior surfaces. */
@Mixin(ChunkStatusTasks.class)
abstract class TerrainTaskMixin {
    @WrapWithCondition(method = "generateSurface", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;buildSurface("
                    + "Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;"
                    + "Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V"))
    private static boolean ringworld$buildSurface(ChunkGenerator generator, WorldGenRegion region,
            StructureManager structures, RandomState state, ChunkAccess chunk) {
        return !RingGenerationBoundary.skipExteriorTerrain(generator, chunk);
    }
}
