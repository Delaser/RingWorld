package dev.ringworld.mixin;
import dev.ringworld.world.RingWorldGeneratorAccess;
import dev.ringworld.world.RingSurfaceSamplingContext;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import java.util.Set;
/** Preserve the scoped surface-noise mapping through 26.4 terrain material sampling. */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class PeriodicSurfaceSystemMixin implements RingWorldGeneratorAccess {
    @Redirect(method = "buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;Lnet/minecraft/world/level/levelgen/NoiseSettings;)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/ChunkTerrainBuilder;fillChunk(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/chunk/CarvingMask;)V"))
    private void ringworld$surface(ChunkTerrainBuilder builder, ChunkAccess chunk, NoiseChunk noise,
            net.minecraft.world.level.chunk.CarvingMask mask) {
        if (ringworld$getGeometry() != null && Boolean.getBoolean("ringworld.strongholdTest")) {
            // fillChunk applies carving and surface materials to these precomputed noise columns.
            // WORLD_SURFACE_WG on the finished chunk no longer reports the same generation stage.
            var heights = (NoiseChunkHeightAccessor)(Object)noise;
            int firstY = noise.volume().minBlockY();
            dev.ringworld.world.RingMinecraftFixtureAccess.captureNoiseHeights(chunk,
                    (x, z) -> firstY + heights.ringworld$columnMaxY(x, z) + 1);
        }
        Runnable build = () -> builder.fillChunk(chunk, noise, mask);
        if (ringworld$getGeometry() == null) build.run();
        else RingSurfaceSamplingContext.run(ringworld$getGeometry(), ringworld$getTerrainNoiseMapping(), build);
    }
}
