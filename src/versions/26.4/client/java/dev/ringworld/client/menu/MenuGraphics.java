package dev.ringworld.client.menu;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteOrder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** Render thread only. Reuse a single native image and GPU allocation while the title is visible. */
final class MenuGraphics {
    private NativeImage image;
    private TextureResources texture;

    static void sprite(GuiGraphicsExtractor graphics, Identifier id, int color) {
        graphics.blit(GuiPipeline.TEXTURED, id, 0, 0, 0, 0, 128, 32, 128, 32, color);
    }

    void upload(int[] pixels) {
        if (image == null) image = new NativeImage(Globe.W, Globe.H, false);
        image.getPixelBytes().order(ByteOrder.nativeOrder()).asIntBuffer().put(pixels);
        if (texture == null) {
            texture = TextureResources.from2dImage(() -> "RingWorld title", image);
        } else {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.writeToTexture(texture.texture(), image.getPixelBytes(), 0, 0, 0, 0, Globe.W, Globe.H);
            encoder.submit();
        }
    }

    void draw(GuiGraphicsExtractor graphics) {
        graphics.blit(texture.textureView(), texture.sampler(), 0, 0, Globe.W, Globe.H, 0, 1, 0, 1);
    }

    void close() {
        if (texture != null) texture.close();
        if (image != null) image.close();
        texture = null;
        image = null;
    }
}
