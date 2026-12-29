package dev.ringworld.client.menu;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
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
            manager.registerAndLoad(Orbit.texture(layer.name), new SkyTexture(layer));
        }
        registered = manager;
    }

    @Override
    public TextureContents loadContents(ResourceManager resources) throws IOException {
        if (resources.getResource(resourceId()).isPresent()) return super.loadContents(resources);
        int[] pixels = layer.pixels();
        var image = new NativeImage(SkyPixels.W, SkyPixels.H, false);
        try {
            MemoryUtil.memIntBuffer(image.getPointer(), pixels.length).put(pixels);
            return new TextureContents(image, new TextureMetadataSection(true, true, MipmapStrategy.AUTO,
                    TextureMetadataSection.DEFAULT_ALPHA_CUTOFF_BIAS));
        } catch (RuntimeException | Error failure) {
            image.close();
            throw failure;
        }
    }
}
