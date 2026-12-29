package dev.ringworld.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Address valid only while the title owns the image on the render thread. */
@Mixin(NativeImage.class)
public interface OrbitalPixels {
    @Accessor("pixels") long ringworld$menuPixels();
}
