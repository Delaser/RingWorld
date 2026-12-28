package dev.ringworld.client.mixin;

import dev.ringworld.client.RingWorldClientSession;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.client.RingWorldCreationUiTestClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clears static RingWorld state whenever Minecraft tears down a world. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void ringworld$boundPresentationChart(CallbackInfo ci) {
        dev.ringworld.client.chart.ClientChartRebase.tick((Minecraft) (Object) this);
    }

    @Inject(
            method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
            at = @At("HEAD"))
    private void ringworld$clearDisconnectSession(Screen nextScreen,
                                                  boolean keepResourcePacks,
                                                  boolean showDisconnectScreen,
                                                  CallbackInfo ci) {
        RingWorldClientSession.clear();
    }

    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    private void ringworld$clearClientSession(Screen nextScreen, CallbackInfo ci) {
        RingWorldClientSession.clear();
    }

    @Inject(method = "onResourceLoadFinished", at = @At("HEAD"))
    private void ringworld$refreshAtlasMaterials(CallbackInfo ci) {
        // The loaded pack owns the block models and sprite colors used by Atlas walls.
        if (((Minecraft)(Object)this).level != null) RingSurfaceTextureRenderer.clear();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ringworld$closeAtlas(CallbackInfo ci) {
        RingSurfaceTextureRenderer.clear();
    }

    /** Menu rendering does not reach either loader's level-render callback. */
    @Inject(method = "renderFrame", at = @At("TAIL"))
    private void ringworld$recordCreationUiTestFrame(boolean advanceGameTime, CallbackInfo ci) {
        RingWorldCreationUiTestClient.frameRendered();
    }
}
