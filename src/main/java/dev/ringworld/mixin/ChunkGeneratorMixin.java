package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingGenerationBoundary;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import dev.ringworld.world.RingIndustrialElementPlacement;
import net.minecraft.world.level.levelgen.Heightmap;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps finite-band mutations in the asynchronous generation pipeline. */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
    @Inject(method = "createStructures", at = @At("HEAD"))
    private void ringworld$reserveFortress(RegistryAccess registries, ChunkGeneratorStructureState state,
                                          StructureManager manager, ChunkAccess chunk,
                                          StructureTemplateManager templates, CallbackInfo ci) {
        RingNether.reserveFortress(state, manager, chunk);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), cancellable = true)
    private void ringworld$skipExteriorFeatures(WorldGenLevel world, ChunkAccess chunk,
                                                StructureManager structures, CallbackInfo ci) {
        RingWorldGeneratorAccess access = ringworld$access();
        if (access == null) return;
        RingGeometry geometry = access.ringworld$getGeometry();
        if (geometry == null) return;
        if (!RingGenerationBoundary.isExterior(chunk, geometry)) {
            if (world.getLevel().dimension() == net.minecraft.world.level.Level.OVERWORLD
                    && access.ringworld$getGenerationSettings().valleyRiver()) {
                var field = access.ringworld$riverField(world.getLevel().getChunkSource().randomState());
                dev.ringworld.world.RingRiverWater.fill(chunk, field, ((ChunkGenerator)(Object)this).getSeaLevel());
            }
            return;
        }
        // An adjacent interior feature can spill a few blocks into this chunk
        // before its own feature stage. Clear those off-thread, then leave the
        // exterior empty without scheduling live chunk updates.
        RingGenerationBoundary.clearExterior(chunk);
        ci.cancel();
    }

    @Inject(method = "applyBiomeDecoration", at = @At("TAIL"))
    private void ringworld$buildRimAfterFeatures(WorldGenLevel world, ChunkAccess chunk,
                                                 StructureManager structures, CallbackInfo ci) {
        RingWorldGeneratorAccess access = ringworld$access();
        if (access == null) return;
        RingGeometry geometry = access.ringworld$getGeometry();
        if (geometry != null) {
            RingGenerationBoundary.installRim(chunk, geometry, access.ringworld$getWallHeight(),
                    access.ringworld$getWallStyle(), world.getSeed());
            RingGenerationBoundary.installUnderside(chunk, geometry,
                    access.ringworld$getWallStyle(), world.getSeed());
            RingIndustrialElementPlacement.install(chunk, geometry, access.ringworld$getWallHeight(),
                    access.ringworld$getWallStyle(), world.getSeed(), (x, z) ->
                            ((ChunkGenerator)(Object)this).getBaseHeight(x, z,
                                    Heightmap.Types.WORLD_SURFACE_WG, world,
                                    world.getLevel().getChunkSource().randomState()));
        }
    }

    private RingWorldGeneratorAccess ringworld$access() {
        return (Object) this instanceof RingWorldGeneratorAccess access ? access : null;
    }
}
