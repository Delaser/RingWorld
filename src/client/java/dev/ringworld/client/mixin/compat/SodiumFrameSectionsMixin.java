package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.render.RingDrawableSectionView;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Publish the same section manager Sodium just prepared, before the ring draws. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
abstract class SodiumFrameSectionsMixin {
    @Shadow private RenderSectionManager renderSectionManager;

    @Inject(method = "setupTerrain", at = @At("RETURN"))
    private void ringworld$publishFrameSections(CallbackInfo ci) {
        if (Minecraft.getInstance().levelRenderer instanceof RingDrawableSectionView.FrameOwner owner
                && (Object)renderSectionManager instanceof RingDrawableSectionView sections) {
            owner.ringworld$useFrameSections(sections);
        }
    }
}
