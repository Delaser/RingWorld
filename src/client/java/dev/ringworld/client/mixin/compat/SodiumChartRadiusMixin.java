package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumChartTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Limit only the preliminary pass. Ordinary culling always uses the user's distance. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumChartRadiusMixin implements SodiumChartTracker.LimitedBuild {
    @Unique private boolean ringworld$preparing;

    @Override public void ringworld$preparing(boolean preparing) {
        ringworld$preparing = preparing;
    }

    @ModifyVariable(method = "createTerrainRenderList", at = @At("HEAD"), argsOnly = true,
            ordinal = 0, require = 1, allow = 1)
    private int ringworld$visibilityFrame(int frame) {
        return SodiumChartTracker.visibilityFrame(frame, ringworld$preparing);
    }

    @ModifyArg(method = "createTerrainRenderList", index = 2, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = SodiumChartTracker.VISIBLE_CALL))
    private float ringworld$nearSections(float distance) {
        return SodiumChartTracker.searchDistance(distance, ringworld$preparing);
    }
}
