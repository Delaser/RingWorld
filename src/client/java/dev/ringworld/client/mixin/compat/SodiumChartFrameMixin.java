package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumChartTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Use Sodium's own immediate terrain pass for the first frame in the new image. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
abstract class SodiumChartFrameMixin {
    @Shadow private ClientLevel level;

    @ModifyVariable(method = "setupTerrain(Lnet/minecraft/client/Camera;"
            + "Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;"
            + "Lnet/caffeinemc/mods/sodium/client/util/FogParameters;ZZLorg/joml/Matrix4f;)V",
            at = @At("HEAD"), ordinal = 1, argsOnly = true, require = 0, allow = 1)
    private boolean ringworld$drawShiftedTerrain(boolean immediate) {
        // Consume even when the caller already requested immediate rendering.
        return SodiumChartTracker.takeRefresh(level, immediate) || immediate;
    }
}
