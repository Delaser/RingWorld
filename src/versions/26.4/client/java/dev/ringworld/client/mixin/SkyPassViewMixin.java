package dev.ringworld.client.mixin;

import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.ringworld.client.render.RingSkyView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** The fog compositor normally allocates a color-only sky. The ring mesh needs depth for self-occlusion. */
@Mixin(LevelRenderer.class)
abstract class SkyPassViewMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Shadow @Final private LevelTargetBundle targets;

    @ModifyArgs(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;createInternal(Ljava/lang/String;Lcom/mojang/blaze3d/resource/ResourceDescriptor;)Lcom/mojang/blaze3d/resource/ResourceHandle;"))
    private void ringworld$addSkyDepth(Args args) {
        if (!"sky".equals(args.get(0)) || ((RingSkyView.Holder)levelRenderState.skyRenderState).ringworld$view() == null) return;
        RenderTargetDescriptor sky = args.get(1);
        args.set(1, new RenderTargetDescriptor(sky.width(), sky.height(), sky.color(),
                new RenderTargetDescriptor.TextureProperties(null, GpuFormat.D32_FLOAT)));
    }

    @Redirect(method = "lambda$addSkyPass$0", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;)Lcom/mojang/renderpearl/api/commands/RenderPass;"))
    private RenderPass ringworld$openSkyPass(CommandEncoder encoder, Supplier<String> label, RenderPassLayout layout,
            GpuTextureView color, Optional<Vector4fc> clearColor) {
        var sky = targets.sky.get();
        if (!sky.hasDepth()) return encoder.createRenderPass(label, layout, color, clearColor);
        return encoder.createRenderPass(label, RenderPassLayouts.COLOR_DEPTH, color, clearColor,
                sky.getDepthTextureView(), OptionalDouble.of(0.0));
    }
}
