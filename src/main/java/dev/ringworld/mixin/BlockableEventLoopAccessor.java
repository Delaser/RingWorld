package dev.ringworld.mixin;

import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Distinguish the outer tick wait from nested waits inside an unfinished server task. */
@Mixin(BlockableEventLoop.class)
public interface BlockableEventLoopAccessor {
    @Accessor("blockingCount")
    int ringworld$blockingDepth();
}
