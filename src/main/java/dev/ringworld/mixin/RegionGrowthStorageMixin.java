package dev.ringworld.mixin;

import dev.ringworld.server.RingRegionGrowth;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Enabled only from the loaded Overworld's vanilla chunk worker. */
@Mixin(RegionFileStorage.class)
abstract class RegionGrowthStorageMixin implements RingRegionGrowth.Control {
    @Shadow @Final private boolean sync;
    @Unique private volatile boolean ringworld$grow;

    @Override public void ringworld$enableGrowth() {
        ringworld$grow = sync && !Boolean.getBoolean("ringworld.disableRegionGrowth");
    }

    @Inject(method = "getRegionFile", at = @At("RETURN"), require = 0)
    private void ringworld$enableFile(CallbackInfoReturnable<RegionFile> cir) {
        if (!ringworld$grow) return;
        RegionFile region = cir.getReturnValue();
        if (region instanceof RingRegionGrowth.Control control && region.getClass() == RegionFile.class)
            control.ringworld$enableGrowth();
    }
}
