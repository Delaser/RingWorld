package dev.ringworld.mixin;

import dev.ringworld.server.RingChunkLoadState;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1.20.1 marks a chunk dirty while restoring status, light and structure maps.
 * Preserve the incoming flag around each of those exact vanilla calls only.
 * Never clear at method exit: vanilla shouldSave, loader events and subsequent
 * generation or gameplay edits must still request a save.
 */
@Mixin(ChunkSerializer.class)
abstract class ChunkLoadStateMixin {
    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ProtoChunk;setStatus(Lnet/minecraft/world/level/chunk/ChunkStatus;)V"))
    private static void ringworld$setStatus(ProtoChunk chunk, ChunkStatus value,
            ServerLevel level, PoiManager poi, ChunkPos pos, CompoundTag source) {
        boolean clean = level.dimension() == Level.OVERWORLD
                && RingChunkLoadState.initializing(chunk, value, pos, source);
        chunk.setStatus(value);
        if (clean) chunk.setUnsaved(false);
    }

    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;setLightCorrect(Z)V"))
    private static void ringworld$setLightCorrect(ChunkAccess chunk, boolean value,
            ServerLevel level, PoiManager poi, ChunkPos pos, CompoundTag source) {
        boolean clean = level.dimension() == Level.OVERWORLD
                && RingChunkLoadState.initializing(chunk, chunk.getStatus(), pos, source);
        chunk.setLightCorrect(value);
        if (clean) chunk.setUnsaved(false);
    }

    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;setAllStarts(Ljava/util/Map;)V"))
    private static void ringworld$setAllStarts(ChunkAccess chunk, Map<Structure, StructureStart> value,
            ServerLevel level, PoiManager poi, ChunkPos pos, CompoundTag source) {
        boolean clean = level.dimension() == Level.OVERWORLD
                && RingChunkLoadState.initializing(chunk, chunk.getStatus(), pos, source);
        chunk.setAllStarts(value);
        if (clean) chunk.setUnsaved(false);
    }

    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;setAllReferences(Ljava/util/Map;)V"))
    private static void ringworld$setAllReferences(ChunkAccess chunk, Map<Structure, LongSet> value,
            ServerLevel level, PoiManager poi, ChunkPos pos, CompoundTag source) {
        boolean clean = level.dimension() == Level.OVERWORLD
                && RingChunkLoadState.initializing(chunk, chunk.getStatus(), pos, source);
        chunk.setAllReferences(value);
        if (clean) chunk.setUnsaved(false);
    }
}
