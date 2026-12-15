package dev.ringworld.client.mixin;

import dev.ringworld.client.RingDistortionTuning;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MouseHandler.class)
abstract class AxisFlightMouseMixin {
    // Keep mouse movement screen-relative while the player's new up differs from the camera's.
    @Redirect(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void ringworld$turn(LocalPlayer player, double x, double y) {
        float roll = ((RingDistortionTuning.AxisView)player).ringworld$roll(1f);
        if (roll == 0) {
            player.turn(x, y);
            return;
        }
        double c = Math.cos(roll), s = Math.sin(roll);
        player.turn(x * c + y * s, y * c - x * s);
    }
}
