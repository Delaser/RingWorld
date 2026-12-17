package dev.ringworld.platform.forge.mixin;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.loading.ForgeLoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ForgeLoadingOverlay.class)
public abstract class ForgeLoadingOverlayMixin {
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/fml/earlydisplay/DisplayWindow;close()V",
            shift = At.Shift.AFTER, remap = false))
    private void ringworld$restoreVsyncAfterEarlyDisplay(CallbackInfo ci) {
        // Legacy NeoForge renders its loading overlay with swap interval zero.
        Minecraft client = Minecraft.getInstance();
        client.getWindow().updateVsync(client.options.enableVsync().get());
    }
}
