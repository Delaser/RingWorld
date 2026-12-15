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
    @Unique private volatile C2meRingPeriod.Chart ringworld$topology;

    @Override public C2meRingPeriod.Chart ringworld$chart() { return ringworld$topology; }
    @Override public void ringworld$setChart(C2meRingPeriod.Chart chart) { ringworld$topology = chart; }
}
