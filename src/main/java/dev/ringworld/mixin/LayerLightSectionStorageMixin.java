package dev.ringworld.mixin;

import org.spongepowered.asm.mixin.injection.ModifyArg;
import dev.ringworld.server.RingAtlasLightBatch;
import dev.ringworld.server.RingAtlasPregenerationService;
import dev.ringworld.server.RingLightSectionStorage;
import dev.ringworld.server.RingLightSectionTable;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LayerLightSectionStorage.class)
abstract class LayerLightSectionStorageMixin {
    @Unique private RingAtlasLightBatch ringworld$blockUpdates;

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/lighting/DataLayerStorageMap;copy()Lnet/minecraft/world/level/lighting/DataLayerStorageMap;"))
    private DataLayerStorageMap<?> ringworld$initializeTable(DataLayerStorageMap<?> map,
            LightLayer layer, LightChunkGetter chunks, DataLayerStorageMap<?> initial) {
        boolean serverOverworld = chunks.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD;
        if (serverOverworld) {
            ServerLevel level = (ServerLevel) chunks.getLevel();
            if (layer == LightLayer.BLOCK) {
                ringworld$blockUpdates = new RingAtlasLightBatch(
                        task -> ((RingAtlasLightBatch.Owner) level).ringworld$lightMailbox().execute(task),
                        (x, z) -> RingAtlasPregenerationService.blockLightPublished(level, x, z));
            }
            // Opt in before the first snapshot is published or any lighting tasks can run.
            ((RingLightSectionStorage) map).ringworld$table(new RingLightSectionTable<>());
        }
        dev.ringworld.server.RingLightSectionRuntimeProbe.verify(map, layer, serverOverworld);
        return map.copy();
    }

    // Observe the published map at the producer. Chunk providers may replace the
    // notification implementation or deliver updates without a main-thread task.
    @ModifyArg(index = 1, method = "swapSectionMap", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LightChunkGetter;onLightUpdate(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/SectionPos;)V"))
    private SectionPos ringworld$recordLightColumn(SectionPos pos) {
        if (ringworld$blockUpdates != null) ringworld$blockUpdates.add(pos.x(), pos.z());
        return pos;
    }

    @Inject(method = "swapSectionMap", at = @At("RETURN"))
    private void ringworld$publishLightColumns(CallbackInfo ci) {
        if (ringworld$blockUpdates != null) ringworld$blockUpdates.publish();
    }
}
