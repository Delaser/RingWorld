package dev.ringworld.mixin;

import dev.ringworld.server.RingRegionGrowth;
import dev.ringworld.server.RingRegionUpgradeScan;
import java.util.BitSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    // Only batch reads inside the vanilla supplier. A replacement chunk store
    // may own the entire scheduling method and must keep its own async scan.
    // If a future version changes the supplier, keep its original behaviour.
    // Synthetic supplier names are not remapped by the annotation processor.
    @Inject(method = {"lambda$createOldDataForRegion$1(II)Ljava/util/BitSet;",
            "method_42334(II)Ljava/util/BitSet;", "m_223503_(II)Ljava/util/BitSet;"}, remap = false, allow = 1,
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ringworld$batchVanillaReads(int regionX, int regionZ, CallbackInfoReturnable<BitSet> ci) {
        if (ringworld$regionReads) {
            ci.setReturnValue(RingRegionUpgradeScan.read(this, regionX, regionZ, this::isOldChunk));
        }
    }
}
