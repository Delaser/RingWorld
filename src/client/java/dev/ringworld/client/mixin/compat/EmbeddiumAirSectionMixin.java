package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.EmbeddiumAirGraph;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSection", remap = false)
abstract class EmbeddiumAirSectionMixin implements EmbeddiumAirGraph.Node {
    @Shadow @Final @Mutable private int chunkX;
    @Shadow @Final @Mutable private int chunkZ;

    @Override public void ringworld$translateAir(int x, int z) {
        chunkX = x;
        chunkZ = z;
    }
}
