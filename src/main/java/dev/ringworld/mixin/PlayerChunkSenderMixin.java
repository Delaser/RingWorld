package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingCameraSpace;
import dev.ringworld.world.RingChunkFilter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
    // Both caches share this queue. Change only the sort origin of already admitted chunks.
    @ModifyExpressionValue(method = "sendNextChunks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"))
    private ChunkPos ringworld$deliveryCenter(ChunkPos body, ServerPlayer player) {
        var eye = player.getCamera();
        if (eye instanceof RingCameraSpace.Secondary secondary && eye.level() == player.level()
                && !eye.isRemoved() && RingWorldServer.periodic(player.serverLevel())
                && secondary.getCameraChunks() instanceof RingChunkFilter window) {
            return window.center();
        }
        return body;
    }
}
