package dev.ringworld.mixin;

import dev.ringworld.server.RingRegionGrowth;
import dev.ringworld.server.RingRegionUpgradeScan;
import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Preserve vanilla's worker pool, region cache, pending writes and version-specific classifier. */
@Mixin(IOWorker.class)
abstract class RegionUpgradeScanMixin implements RingRegionUpgradeScan.Control, ChunkScanAccess {
    @Shadow @Final private RegionFileStorage storage;
    @Unique private volatile boolean ringworld$regionReads;
    @Shadow private boolean isOldChunk(CompoundTag tag) { throw new AssertionError(); }

    @Override public void ringworld$enableRegionReads() {
        ringworld$regionReads = true;
        if ((Object) storage instanceof RingRegionGrowth.Control control
                && storage.getClass() == RegionFileStorage.class)
            control.ringworld$enableGrowth();
    }

    @Redirect(method = "createOldDataForRegion", require = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;"
                    + "Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<BitSet> ringworld$queueRegionReads(
            Supplier<BitSet> task, Executor executor,
            int regionX, int regionZ) {
        if (!ringworld$regionReads) return CompletableFuture.supplyAsync(task, executor);
        Supplier<BitSet> batched = () -> RingRegionUpgradeScan.read(this, regionX, regionZ, this::isOldChunk);
        return CompletableFuture.supplyAsync(batched, executor);
    }
}
