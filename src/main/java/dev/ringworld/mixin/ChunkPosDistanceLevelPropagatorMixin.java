package dev.ringworld.mixin;

import dev.ringworld.world.RingChunkLevelContext;
import dev.ringworld.world.RingGeometry;
import net.minecraft.server.level.ChunkTracker;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Joins ticket and simulation neighbours across the active periodic axes. */
@Mixin(ChunkTracker.class)
abstract class ChunkPosDistanceLevelPropagatorMixin {
    @Unique private final RingChunkLevelContext.Tracker ringworld$tracker = new RingChunkLevelContext.Tracker();

    @Inject(method = "checkNeighborsAfterUpdate", at = @At("HEAD"))
    private void ringworld$bindTracker(long pos, int level, boolean decreasing, CallbackInfo ci) {
        ringworld$tracker.onPropagation();
    }

    @Redirect(
            method = {"checkNeighborsAfterUpdate", "getComputedLevel"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"))
    private long ringworld$periodicNeighbor(int x, int z) {
        RingGeometry geometry = ringworld$tracker.geometry();
        if (geometry == null) return ChunkPos.pack(x, z);
        return ChunkPos.pack(Math.floorMod(x, geometry.circumferenceChunks()), geometry.wrapChunkZ(z));
    }
}
