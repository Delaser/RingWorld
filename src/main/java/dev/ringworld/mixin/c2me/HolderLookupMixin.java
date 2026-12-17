package dev.ringworld.mixin.c2me;

import dev.ringworld.server.C2meRingPeriod;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "com.ishland.flowsched.scheduler.StatusAdvancingScheduler", remap = false)
abstract class HolderLookupMixin {
    @ModifyVariable(method = {"getHolder", "getOrCreateHolder"}, at = @At("HEAD"), argsOnly = true, index = 1, require = 2)
    private Object ringworld$holderKey(Object key) {
        return this instanceof C2meRingPeriod chart && key instanceof ChunkPos pos
                ? chart.ringworld$canonical(pos) : key;
    }
}
