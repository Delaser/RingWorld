package dev.ringworld.client.menu;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/** Render thread only. Reuse a single native image and GPU allocation while the title is visible. */
final class MenuGraphics {
    private NativeImage image;
    private DynamicTexture texture;

    static void sprite(GuiGraphicsExtractor graphics, Identifier id, int color) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, 128, 32, 128, 32, color);
    }

    void upload(int[] pixels) {
        if (image == null) image = new NativeImage(Globe.W, Globe.H, false);
        MemoryUtil.memIntBuffer(image.getPointer(), pixels.length).put(pixels);
        if (texture == null) texture = new DynamicTexture(() -> "RingWorld title", image);
        else texture.upload();
    }

    void draw(GuiGraphicsExtractor graphics) {
        graphics.blit(texture.getTextureView(), texture.getSampler(), 0, 0, Globe.W, Globe.H, 0, 1, 0, 1);
    }

    void close() {
        if (texture != null) texture.close();
        else if (image != null) image.close(); // DynamicTexture takes ownership after successful construction.
        texture = null;
        image = null;
    }
}
