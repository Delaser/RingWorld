package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.world.RingChunkFilter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Change only how vanilla ranks chunks already admitted to this player's queue. */
@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
    @ModifyExpressionValue(
            method = "sendNextChunks(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"),
            require = 1, allow = 1)
    private ChunkPos ringworld$prioritizeActiveView(ChunkPos original, @Local(argsOnly = true) ServerPlayer player) {
        return RingChunkFilter.sendOrigin(player.getChunkTrackingView(), original);
    }
}
