package dev.ringworld.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.render.RingPostShader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve each effect's fragment program, pass targets, uniforms and render state. */
@Mixin(PostChain.class)
abstract class PostChainVertexMixin {
    @ModifyExpressionValue(method = "createPass", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/PostChainConfig$Pass;vertexShaderId()Lnet/minecraft/resources/Identifier;"),
            require = 1, allow = 1)
    private static Identifier ringworld$resolvePostVertex(Identifier original) {
        return RingPostShader.vertex(original,
                path -> Minecraft.getInstance().getResourceManager().getResource(path).isPresent());
    }
}
