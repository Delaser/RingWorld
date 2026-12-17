package dev.ringworld.mixin;

import dev.ringworld.world.RingStructureStateAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import dev.ringworld.world.RingStructurePlacementAccess;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StructurePlacement.class)
abstract class StructurePlacementMixin implements RingStructurePlacementAccess {
    @Shadow protected abstract StructurePlacement.FrequencyReductionMethod frequencyReductionMethod();
    @Shadow protected abstract float frequency();
    @Shadow protected abstract int salt();
    @Shadow protected abstract Optional<StructurePlacement.ExclusionZone> exclusionZone();

    @Override
    public boolean ringworld$allowsCandidate(ChunkGeneratorStructureState state, int x, int z) {
        float probability = frequency();
        if (probability < 1.0F && !frequencyReductionMethod().shouldGenerate(
                state.getLevelSeed(), salt(), x, z, probability)) return false;
        return exclusionZone().map(zone -> !state.hasStructureChunkInRange(
                zone.otherSet(), x, z, zone.chunkCount())).orElse(true);
    }

    @Inject(method = "isStructureChunk", at = @At("RETURN"), cancellable = true)
    private void ringworld$allowSavedMonument(ChunkGeneratorStructureState state, int x, int z,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (!(state instanceof RingStructureStateAccess access)
                || !access.ringworld$isGuaranteedOceanMonumentCandidate(this, x, z)) return;
        cir.setReturnValue(ringworld$allowsCandidate(state, x, z));
    }
}
