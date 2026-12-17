package dev.ringworld.mixin.c2me;

import dev.ringworld.world.RingCompiledDensity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "com.ishland.c2me.opts.dfc.common.gen.CompiledDensityFunction",
        "com.ishland.c2me.opts.dfc.common.gen.jvm.CompiledDensityFunction"
}, remap = false)
abstract class CompiledDensity implements RingCompiledDensity { }
