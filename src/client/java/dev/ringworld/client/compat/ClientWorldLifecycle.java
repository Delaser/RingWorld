package dev.ringworld.client.compat;

import dev.ringworld.RingWorldMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 1.20.1 local-world lifecycle for automated clients. */
public final class ClientWorldLifecycle {
    private ClientWorldLifecycle() { }

    public static void openWorld(Minecraft client, String name, Runnable onCancel) {
        Screen cancelled = new Screen(Component.literal(name)) {
            @Override
            protected void init() {
                onCancel.run();
            }
        };
        client.createWorldOpenFlows().loadLevel(cancelled, name);
    }

    public static void disconnect(Minecraft client, Component reason) {
        RingWorldMod.LOGGER.info("Disconnecting test client: {}", reason.getString());
        if (client.level != null) client.level.disconnect();
        client.clearLevel(new TitleScreen());
    }
}
