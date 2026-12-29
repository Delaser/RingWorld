package dev.ringworld.client.menu;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ringworld.client.mixin.OrbitalPixels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.system.MemoryUtil;

/** DynamicTexture owns the image after registration. Release through the same manager. */
final class MenuGraphics {
    private static final ResourceLocation FRAME = Orbit.texture("live-frame");
    private NativeImage image;
    private DynamicTexture texture;

    static void copy(NativeImage image, int[] pixels) {
        if (image.getWidth() * image.getHeight() != pixels.length) throw new IllegalArgumentException("Frame size");
        long address = ((OrbitalPixels) (Object) image).ringworld$menuPixels();
        if (address == 0) throw new IllegalStateException("Frame closed");
        MemoryUtil.memIntBuffer(address, pixels.length).put(pixels);
    }

    static void sprite(GuiGraphics graphics, ResourceLocation id, int color) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
                (color & 255) / 255f, (color >>> 24) / 255f);
        try {
            graphics.blit(id, 0, 0, 0f, 0f, 128, 32, 128, 32);
        } finally {
            graphics.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }

    void upload(int[] pixels) {
        if (image == null) image = new NativeImage(Globe.W, Globe.H, false);
        copy(image, pixels);
        if (texture == null) {
            texture = new DynamicTexture(image);
            Minecraft.getInstance().getTextureManager().register(FRAME, texture);
        } else texture.upload();
    }

    void draw(GuiGraphics graphics) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.blit(FRAME, 0, 0, 0f, 0f, Globe.W, Globe.H, Globe.W, Globe.H);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(FRAME);
        else if (image != null) image.close();
        texture = null;
        image = null;
    }
}
