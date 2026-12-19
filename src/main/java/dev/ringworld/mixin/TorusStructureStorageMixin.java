package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingStructureWindow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve vanilla's reference radius and warnings while measuring canonical keys on the torus. */
@Mixin(SerializableChunkData.class)
abstract class TorusStructureStorageMixin {
    // The static unpacking predicate has no world argument. Carry only the current
    // read's geometry, restoring any enclosing read even after a decode failure.
    @Unique private static final ScopedValue<RingGeometry> ringworld$reading = ScopedValue.newInstance();

    @WrapMethod(method = "read")
    private ProtoChunk ringworld$read(ServerLevel world, PoiManager poi, RegionStorageInfo info,
                                      ChunkPos chunk, Operation<ProtoChunk> original) {
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        if (ring == null && !ringworld$reading.isBound()) return original.call(world, poi, info, chunk);
        return ScopedValue.where(ringworld$reading, ring).call(() -> original.call(world, poi, info, chunk));
    }

    @WrapOperation(method = "lambda$unpackStructureReferences$1", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ChunkPos;getChessboardDistance(Lnet/minecraft/world/level/ChunkPos;)I"))
    private static int ringworld$referenceRadius(ChunkPos start, ChunkPos target, Operation<Integer> original) {
        var ring = ringworld$reading.isBound() ? ringworld$reading.get() : null;
        return ring == null ? original.call(start, target) : RingStructureWindow.referenceDistance(start, target, ring);
    }
}
