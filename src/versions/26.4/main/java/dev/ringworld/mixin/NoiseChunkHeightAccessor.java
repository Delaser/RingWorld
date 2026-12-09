package dev.ringworld.mixin;

import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reads the density/aquifer result that vanilla passes to its terrain builder. */
@Mixin(NoiseChunk.class)
public interface NoiseChunkHeightAccessor {
    @Invoker("getColumnMaxY")
    int ringworld$columnMaxY(int x, int z);
}
