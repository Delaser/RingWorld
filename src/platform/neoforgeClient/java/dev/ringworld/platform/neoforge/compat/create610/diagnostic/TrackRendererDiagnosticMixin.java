package dev.ringworld.platform.neoforge.compat.create610.mixin.diagnostic;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRenderDiagnostics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Property-gated fixture-only ABI instrumentation, excluded from production mixin counts. */
@Mixin(targets = "com.simibubi.create.content.trains.track.TrackRenderer", remap = false)
abstract class TrackRendererDiagnosticMixin {
    private static final String RENDER_SAFE =
            "renderSafe(Lcom/simibubi/create/content/trains/track/TrackBlockEntity;F"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
    private static final String RENDER_BEZIER =
            "renderBezierTurn(Lnet/minecraft/world/level/Level;"
                    + "Lcom/simibubi/create/content/trains/track/BezierConnection;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V";

    @WrapMethod(method = RENDER_SAFE, require = 1, expect = 1, allow = 1)
    private void ringworld$observeOffFrame(
            @Coerce Object owner, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int light, int overlay, Operation<Void> original) {
        RingCreate610TrackRenderDiagnostics.beginOffFrame(owner, poseStack);
        try {
            original.call(owner, partialTick, poseStack, buffers, light, overlay);
        } finally {
            RingCreate610TrackRenderDiagnostics.endOffFrame();
        }
    }

    @WrapOperation(
            method = RENDER_SAFE,
            at = @At(value = "INVOKE",
                    target = "Ldev/engine_room/flywheel/api/visualization/VisualizationManager;"
                            + "supportsVisualization(Lnet/minecraft/world/level/LevelAccessor;)Z"),
            require = 1, expect = 1, allow = 1)
    private boolean ringworld$recordVisualizationDecision(
            LevelAccessor level, Operation<Boolean> original) {
        boolean supported = original.call(level);
        RingCreate610TrackRenderDiagnostics.recordSupportsVisualization(supported);
        return supported;
    }

    @Redirect(
            method = RENDER_SAFE,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/MultiBufferSource;"
                            + "getBuffer(Lnet/minecraft/client/renderer/RenderType;)"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;"),
            require = 1, expect = 1, allow = 1)
    private VertexConsumer ringworld$wrapNativeTerrainSink(
            MultiBufferSource buffers, RenderType sourceLayer) {
        RingCreate610TrackRenderDiagnostics.recordLayerMapping(sourceLayer, sourceLayer);
        return RingCreate610TrackRenderDiagnostics.wrapSink(
                sourceLayer, buffers.getBuffer(sourceLayer));
    }

    @Inject(method = RENDER_BEZIER, at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private static void ringworld$recordBezier(
            net.minecraft.world.level.Level level, @Coerce Object connection,
            PoseStack poseStack, VertexConsumer consumer, CallbackInfo ci) {
        RingCreate610TrackRenderDiagnostics.beginBezier(connection, poseStack);
    }

    @WrapOperation(
            method = RENDER_BEZIER,
            at = @At(value = "INVOKE",
                    target = "Lnet/createmod/catnip/render/SuperByteBuffer;"
                            + "renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"),
            require = 2, expect = 2, allow = 2)
    private static void ringworld$recordSbbCall(
            @Coerce Object buffer, PoseStack poseStack, VertexConsumer consumer,
            Operation<Void> original) {
        RingCreate610TrackRenderDiagnostics.recordSbbCall();
        original.call(buffer, poseStack, consumer);
    }
}
