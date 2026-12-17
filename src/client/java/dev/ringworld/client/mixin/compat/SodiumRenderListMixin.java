package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumListCoverage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists", remap = false)
abstract class SodiumRenderListMixin implements SodiumListCoverage.Owner {
    @Unique private SodiumListCoverage ringworld$coverage;
    public SodiumListCoverage ringworld$coverage() { return ringworld$coverage; }
    public void ringworld$setCoverage(SodiumListCoverage coverage) { ringworld$coverage = coverage; }
}
