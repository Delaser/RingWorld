package dev.ringworld.client.mixin;

import dev.ringworld.client.RingWorldClientSession;
import dev.ringworld.client.RingWorldCreationUiTestClient;
import dev.ringworld.client.menu.OrbitalMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Clears static RingWorld state whenever Minecraft tears down a world. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "getSituationalMusic", at = @At("HEAD"), cancellable = true)
    private void ringworld$selectTitleMusic(CallbackInfoReturnable<Music> ci) {
        Music theme = OrbitalMenu.titleMusic((Minecraft) (Object) this);
        if (theme != null) ci.setReturnValue(theme);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void ringworld$boundPresentationChart(CallbackInfo ci) {
        dev.ringworld.client.chart.ClientChartRebase.tick((Minecraft) (Object) this);
    }

    @Inject(
            method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
            at = @At("HEAD"))
    private void ringworld$clearDisconnectSession(Screen nextScreen,
                                                  boolean keepResourcePacks,
                                                  CallbackInfo ci) {
        RingWorldClientSession.clear();
    }

    @Inject(method = "clearClientLevel", at = @At("HEAD"))
    private void ringworld$clearClientSession(Screen nextScreen, CallbackInfo ci) {
        RingWorldClientSession.clear();
    }

    /** Menu rendering does not reach either loader's level-render callback. */
    @Inject(method = "runTick", at = @At("TAIL"))
    private void ringworld$recordCreationUiTestFrame(boolean advanceGameTime, CallbackInfo ci) {
        RingWorldCreationUiTestClient.frameRendered();
        dev.ringworld.client.RingFloatingAtlasCaptureClient.frameRendered();
        dev.ringworld.client.RingRuntimeFrameEvidence.frame((Minecraft)(Object)this);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ringworld$releaseAtlas(CallbackInfo ci) {
        dev.ringworld.client.render.RingSurfaceTextureRenderer.clear();
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void ringworld$flushRuntimeMeasurements(CallbackInfo ci) {
        dev.ringworld.client.RingRuntimeFrameEvidence.finish();
    }
}
