package dev.ringworld.client.menu;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.system.MemoryUtil;

/** The game owns filtering, resource pack overrides, reload and disposal. */
final class SkyTexture extends SimpleTexture {
    private static TextureManager registered;
    private final SkyLayers layer;

    private SkyTexture(SkyLayers layer) {
        super(Orbit.texture(layer.name));
        this.layer = layer;
    }

    static void install() {
        var manager = Minecraft.getInstance().getTextureManager();
        if (manager == registered) return;
        for (SkyLayers layer : SkyLayers.values()) {
            manager.register(Orbit.texture(layer.name), new SkyTexture(layer));
        }
        registered = manager;
    }

    @Override
    protected TextureImage getTextureImage(ResourceManager resources) {
        if (resources.getResource(Orbit.texture(layer.name)).isPresent()) return super.getTextureImage(resources);
        var image = new NativeImage(SkyPixels.W, SkyPixels.H, false);
        try {
            MenuGraphics.copy(image, layer.pixels());
            return new TextureImage(new TextureMetadataSection(true, true), image);
        } catch (RuntimeException | Error failure) {
            image.close();
            throw failure;
        }
    }
}
