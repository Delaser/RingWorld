package dev.ringworld.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Bridges the chunk holder lookup used for periodic generation regions. */
@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {
    @Invoker("getUpdatingChunkIfPresent")
    ChunkHolder ringworld$getUpdatingChunkIfPresent(long packedPos);
}
