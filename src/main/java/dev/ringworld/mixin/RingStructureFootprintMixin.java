package dev.ringworld.mixin;

import dev.ringworld.world.RingStructureStateAccess;
import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.StructureAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Check the assembled pieces before an extra start enters the chunk and reference graph. */
@Mixin(StructureManager.class)
abstract class RingStructureFootprintMixin {
    @Shadow @Final private LevelAccessor level;

    @Inject(method = "setStartForStructure", at = @At("HEAD"), cancellable = true)
    private void ringworld$fitExtraStart(SectionPos section, Structure structure,
                                          StructureStart start, StructureAccess chunk, CallbackInfo ci) {
        ServerLevel world = level instanceof ServerLevel server ? server
                : level instanceof WorldGenRegion region ? region.getLevel() : null;
        if (world == null || world.dimension() != Level.OVERWORLD || start == null
                || start.getPieces().isEmpty()) return;
        var source = world.getChunkSource();
        if (!(source.getGenerator() instanceof RingWorldGeneratorAccess access)) return;
        var settings = access.ringworld$getGenerationSettings();
        var ring = access.ringworld$getGeometry();
        if (ring == null || !settings.moreStructures() || settings.formatVersion() < 2) return;
        int margin = access.ringworld$getWallStyle().thicknessBlocks();
        var bounds = start.getBoundingBox();
        if (bounds.minZ() >= ring.minWidthZ() + margin && bounds.maxZ() <= ring.maxWidthZ() - margin) return;

        // Only reject unambiguous bonus candidates. Their grid already excludes
        // all native candidates of this placement, including across X = 0.
        var state = source.getGeneratorState();
        var key = world.registryAccess().registryOrThrow(Registries.STRUCTURE).wrapAsHolder(structure);
        var placements = state.getPlacementsForStructure(key);
        var pos = start.getChunkPos();
        if (placements.size() == 1 && state instanceof RingStructureStateAccess grid
                && grid.ringworld$isAdditionalStructureCandidate(placements.get(0), pos.x, pos.z)) {
            ci.cancel();
        }
    }
}
