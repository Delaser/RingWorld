package dev.ringworld.mixin.c2me;

import dev.ringworld.server.C2meRingPeriod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = {
        "com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem",
        "com.ishland.c2me.base.common.scheduler.SchedulingManager",
        "com.ishland.flowsched.scheduler.ItemHolder"
}, remap = false)
abstract class PeriodMixin implements C2meRingPeriod {
    @Unique private volatile int ringworld$period;

    @Override public int ringworld$period() { return ringworld$period; }
    @Override public void ringworld$setPeriod(int chunks) { ringworld$period = chunks; }
}
