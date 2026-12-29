package dev.ringworld.client.mixin;

import dev.ringworld.client.menu.OrbitalMenu;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leave soundtrack selection, volume and gameplay entirely to the game. */
@Mixin(MusicManager.class)
abstract class OrbitalMusicMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ringworld$muteTitle(CallbackInfo ci) {
        if (OrbitalMenu.suppressMusic()) ci.cancel();
    }
}
