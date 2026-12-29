package dev.ringworld.client.mixin;

import dev.ringworld.client.menu.OrbitalMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Opt into the orbital presentation only after the actual game has assembled its buttons. */
@Mixin(TitleScreen.class)
abstract class OrbitalTitleMixin extends Screen {
    @Unique private OrbitalMenu ringworld$orbital;

    protected OrbitalTitleMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void ringworld$initMenu(CallbackInfo ci) {
        ringworld$orbital = OrbitalMenu.install(width, height, children(),
                () -> clearWidgets(), button -> addRenderableWidget(button));
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ringworld$drawMenu(GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo ci) {
        if (ringworld$orbital == null) return;
        ringworld$orbital.draw(graphics, width, height, x, y);
        super.extractRenderState(graphics, x, y, delta);
        ci.cancel();
    }

    @Inject(method = "realmsNotificationsEnabled", at = @At("HEAD"), cancellable = true)
    private void ringworld$hideOverlay(CallbackInfoReturnable<Boolean> ci) {
        if (ringworld$orbital != null) ci.setReturnValue(false);
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void ringworld$releaseMenu(CallbackInfo ci) {
        if (ringworld$orbital != null) ringworld$orbital.leave();
    }
}
