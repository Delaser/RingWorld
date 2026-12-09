package dev.ringworld.client;

import com.mojang.brigadier.CommandDispatcher;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;

final class RingFabricClientAccess {
    private RingFabricClientAccess() {}

    static CommandDispatcher<?> commands(ClientPacketListener connection) {
        return ((dev.ringworld.client.mixin.RingCommandBoxAccess)(Object)connection.commandSuggestions()).ringworld$dispatcher();
    }

    static void registerPipeline() {
        dev.ringworld.client.render.RingSurfaceGpu.registerForVanillaPrecompile();
    }
}
