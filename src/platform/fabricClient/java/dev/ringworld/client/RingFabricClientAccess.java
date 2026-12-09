package dev.ringworld.client;

import com.mojang.brigadier.CommandDispatcher;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;

final class RingFabricClientAccess {
    private RingFabricClientAccess() {}

    static CommandDispatcher<?> commands(ClientPacketListener connection) {
        return connection.getCommands();
    }

    static void registerPipeline() {
        net.minecraft.client.renderer.RenderPipelines.register(RingSurfaceTextureRenderer.pipeline());
    }
}
