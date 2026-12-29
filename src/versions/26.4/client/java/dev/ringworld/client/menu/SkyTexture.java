package dev.ringworld.client.menu;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** The game owns filtering, resource pack overrides, reload and disposal. */
final class SkyTexture extends TextureProvider2d {
    private static TextureManager registered;
    private final SkyLayers layer;

    private SkyTexture(SkyLayers layer) {
        this.layer = layer;
    }

    static void install() {
        var manager = Minecraft.getInstance().getTextureManager();
        if (manager == registered) return;
        for (SkyLayers layer : SkyLayers.values()) {
            manager.registerProvider(Orbit.texture(layer.name), new SkyTexture(layer));
        }
        registered = manager;
    }

    @Override
    public TextureContents prepareState(ResourceManager resources, Identifier id) throws IOException {
        if (resources.getResource(id).isPresent()) return super.prepareState(resources, id);
        int[] pixels = layer.pixels();
        var image = new NativeImage(SkyPixels.W, SkyPixels.H, false);
        try {
            image.getPixelBytes().order(ByteOrder.nativeOrder()).asIntBuffer().put(pixels);
            return new TextureContents(image, new TextureMetadataSection(true, true, MipmapStrategy.AUTO,
                    TextureMetadataSection.DEFAULT_ALPHA_CUTOFF_BIAS));
        } catch (RuntimeException | Error failure) {
            image.close();
            throw failure;
        }
    }
}
