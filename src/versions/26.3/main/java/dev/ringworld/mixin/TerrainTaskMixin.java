package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.world.RingGenerationBoundary;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve vanilla status bookkeeping around the call, including its completion handlers. */
@Mixin(ChunkStatusTasks.class)
abstract class TerrainTaskMixin {
    @WrapOperation(method = "buildTerrain", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;buildTerrain("
                    + "Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;"
                    + "Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;"
                    + "Lnet/minecraft/world/level/biome/BiomeManager;"
                    + "Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;)Ljava/util/concurrent/CompletableFuture;"))
    private static CompletableFuture<ChunkAccess> ringworld$terrain(ChunkGenerator generator, ChunkAccess chunk,
            Blender blender, RandomState state, StructureManager structures, BiomeManager biomes,
            WorldGenRegion region, Set<?> possibleBiomes, Operation<CompletableFuture<ChunkAccess>> original) {
        if (RingGenerationBoundary.skipExteriorTerrain(generator, chunk)) {
            return CompletableFuture.completedFuture(chunk);
        }
        return original.call(generator, chunk, blender, state, structures, biomes, region, possibleBiomes);
    }
}
