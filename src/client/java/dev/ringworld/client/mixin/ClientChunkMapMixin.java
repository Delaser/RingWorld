package dev.ringworld.client.mixin;

import dev.ringworld.client.chunk.RingClientChunkMapAccess;
import dev.ringworld.client.chunk.RingClientChunkMaps;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;

/** Allows a command-scale logical chart change to evict every stale chunk slot. */
@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage")
abstract class ClientChunkMapMixin implements RingClientChunkMapAccess {
    @Shadow @Final private AtomicReferenceArray<LevelChunk> chunks;
    @Shadow private volatile int viewCenterX;
    @Shadow private volatile int viewCenterZ;
    @Shadow protected abstract LevelChunk replace(int index, LevelChunk expected, LevelChunk replacement);

    @Shadow protected abstract boolean inRange(int x, int z);

    @Override
    public boolean ringworld$accepts(int x, int z) {
        return inRange(x, z);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ringworld$bindChunkMap(ClientChunkCache owner, int radius, CallbackInfo ci) {
        RingClientChunkMaps.bind(java.lang.invoke.MethodHandles.lookup());
    }

    @Override
    public int ringworld$centerChunkX() {
        return viewCenterX;
    }

    @Override
    public int ringworld$centerChunkZ() {
        return viewCenterZ;
    }

    @Override
    public void ringworld$clearAllChunks() {
        for (int index = 0; index < chunks.length(); index++) {
            LevelChunk chunk = chunks.get(index);
            if (chunk != null) replace(index, chunk, null);
        }
    }
}
