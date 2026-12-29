package dev.ringworld.platform.neoforge.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public interface CameraPairing {
    @Invoker("updatePlayer")
    void ringworld$updateCameraViewer(ServerPlayer viewer);
}
