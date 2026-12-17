package dev.ringworld.mixin;

import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(LevelChunkTicks.class)
interface TorusPendingTicksAccessor {
    @Accessor("pendingTicks")
    List<? extends SavedTick<?>> ringworld$pendingTicks();
}
