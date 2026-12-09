package dev.ringworld.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class RingGuiScreen extends Screen {
    protected RingGuiScreen(Component title) { super(title); }
}
