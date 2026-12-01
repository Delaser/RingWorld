package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ringworld.client.compat.LegacyTerrainShaders;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader", remap = false)
abstract class SodiumShaderLoaderMixin {
    @ModifyReturnValue(method = "getShaderSource", at = @At("RETURN"), require = 0)
    private static String ringworld$material(String source, ResourceLocation name) {
        return LegacyTerrainShaders.sodium(name, source);
    }
}
