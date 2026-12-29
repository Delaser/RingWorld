package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingCameraSpace;
import dev.ringworld.world.RingChunkFilter;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Rank only the chunks vanilla has already admitted to this player's queue. */
@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
    // Per sender, and only while vanilla selects this batch on the server thread.
    @Unique private RingChunkFilter ringworld$ordering;

    @WrapOperation(
            method = "sendNextChunks(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/network/PlayerChunkSender;collectChunksToSend(Lnet/minecraft/server/level/ChunkMap;Lnet/minecraft/world/level/ChunkPos;)Ljava/util/List;"),
            require = 1, allow = 1)
    private List<LevelChunk> ringworld$prioritizeActiveView(PlayerChunkSender sender, ChunkMap map, ChunkPos origin,
            Operation<List<LevelChunk>> collect, @Local(argsOnly = true) ServerPlayer player) {
        var view = player.getChunkTrackingView();
        var eye = player.getCamera();
        if (eye instanceof RingCameraSpace.Secondary secondary && eye.level() == player.level()
                && !eye.isRemoved() && RingWorldServer.periodic(player.serverLevel())
                && secondary.getCameraChunks() instanceof RingChunkFilter camera) {
            view = camera;
            origin = camera.center();
        }
        var previous = ringworld$ordering;
        try {
            ringworld$ordering = view instanceof RingChunkFilter ring && ring.crossesSeam() ? ring : null;
            return collect.call(sender, map, origin);
        } finally {
            ringworld$ordering = previous;
        }
    }

    // The full batch ranks loaded chunks. The quota-limited path ranks packed keys
    // before resolving holders. Keep the same order without looking up extra chunks.
    @ModifyArg(
            method = "collectChunksToSend",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/Comparator;comparingInt(Ljava/util/function/ToIntFunction;)Ljava/util/Comparator;"),
            index = 0, require = 2, allow = 2)
    private ToIntFunction<Object> ringworld$periodicOrder(ToIntFunction<Object> original) {
        var ring = ringworld$ordering;
        if (ring == null) return original;
        return entry -> {
            if (entry instanceof Long key) return ring.sendDistance(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (entry instanceof LevelChunk chunk) {
                var pos = chunk.getPos();
                return ring.sendDistance(pos.x, pos.z);
            }
            return original.applyAsInt(entry);
        };
    }
}
