package dev.ringworld.mixin;

import dev.ringworld.server.RingRegionGrowth;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.world.level.chunk.storage.RegionFile.class)
abstract class RegionGrowthFileMixin implements RingRegionGrowth.Control {
    @Shadow @Final private FileChannel file;
    @Shadow @Final private Path externalFileDir;
    @Unique private RingRegionGrowth ringworld$growth;

    @Override public void ringworld$enableGrowth() {
        if (ringworld$growth == null) ringworld$growth = new RingRegionGrowth();
    }

    @Inject(method = "write", at = @At("RETURN"), require = 0)
    private void ringworld$afterWrite(CallbackInfo ci) {
        if (ringworld$growth != null) ringworld$growth.afterCommit(file, externalFileDir);
    }
}
