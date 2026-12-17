package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep renderers observing section light in sync with packet replacements. */
@Mixin(LayerLightSectionStorage.class)
abstract class ClientLightPublicationMixin {
    @Shadow @Final protected LightChunkGetter chunkSource;
    @Shadow @Final protected LongSet changedSections;
    @Shadow @Final protected LongSet sectionsAffectedByLightUpdates;

    @Inject(method = "swapSectionMap", at = @At("HEAD"))
    private void ringworld$notifyReplacedSections(CallbackInfo ci) {
        // Installing an entire DataLayer can bypass the per-voxel notification path.
        // Merge before the swap so vanilla coalesces duplicates and notifies only
        // after the new visible snapshot is available. Never force a chunk load.
        if (!changedSections.isEmpty() && chunkSource.getLevel() instanceof ClientLevel level
                && level.dimension() == Level.OVERWORLD && ClientRingState.terrainGeometry() != null) {
            sectionsAffectedByLightUpdates.addAll(changedSections);
        }
    }
}
