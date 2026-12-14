package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.server.RingRegionUpgradeScan;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/** Preserve vanilla's worker pool, region cache, pending writes and version-specific classifier. */
@Mixin(IOWorker.class)
abstract class RegionUpgradeScanMixin implements RingRegionUpgradeScan.Control, ChunkScanAccess {
    @Unique private volatile boolean ringworld$regionReads;
    @Shadow private boolean isOldChunk(CompoundTag tag) { throw new AssertionError(); }

    @Override public void ringworld$enableRegionReads() {
        ringworld$regionReads = true;
    }

    @WrapOperation(method = "createOldDataForRegion", require = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;"
                    + "Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<BitSet> ringworld$queueRegionReads(
            Supplier<BitSet> task, Executor executor, Operation<CompletableFuture<BitSet>> original,
            int regionX, int regionZ) {
        if (!ringworld$regionReads) return original.call(task, executor);
        Supplier<BitSet> batched = () -> RingRegionUpgradeScan.read(this, regionX, regionZ, this::isOldChunk);
        return original.call(batched, executor);
    }
}
