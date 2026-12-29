package dev.ringworld.mixin;

import org.spongepowered.asm.mixin.injection.Redirect;
import dev.ringworld.world.RingGenerationBoundary;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the vanilla status step, but skip generator overrides that decorate exterior surfaces. */
@Mixin(ChunkStatus.class)
abstract class TerrainTaskMixin {
    // 1.20.1 uses a static generation lambda. Target its Fabric and Forge names.
    @Redirect(method = {"method_16569", "m_156246_"}, remap = false, allow = 1,
            at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;buildSurface("
                    + "Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;"
                    + "Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V"))
    private static void ringworld$buildSurface(ChunkGenerator generator, WorldGenRegion region,
            StructureManager structures, RandomState state, ChunkAccess chunk) {
        if (!RingGenerationBoundary.skipExteriorTerrain(generator, chunk)) {
            generator.buildSurface(region, structures, state, chunk);
        }
    }
}
