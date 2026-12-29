package dev.ringworld.client.menu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Adapt the game button drawing signature while keeping focus and input in vanilla. */
abstract class MenuButton extends Button {
    MenuButton(int x, int y, int width, int height, Component label) {
        super(x, y, width, height, label, button -> {}, DEFAULT_NARRATION);
    }

    protected abstract void drawFace(GuiGraphicsExtractor graphics);

    @Override
    protected final void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        drawFace(graphics);
    }
}
