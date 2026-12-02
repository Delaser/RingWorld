package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.client.render.RingDrawableSectionView;
import dev.ringworld.world.RingGeometry;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.VisibleChunkCollector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep the proof tied to the collector that produced the active draw lists. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumSectionReadinessMixin implements RingDrawableSectionView {
    @Shadow @Final private ClientLevel level;
    @Unique private RingDrawableSectionView ringworld$view;

    @Inject(method = "resetRenderLists", at = @At("HEAD"))
    private void ringworld$discardView(CallbackInfo ci) {
        ringworld$view = null;
    }

    @Inject(method = "createTerrainRenderList", at = @At("RETURN"))
    private void ringworld$useCollector(CallbackInfo ci, @Local VisibleChunkCollector collector) {
        ringworld$view = (RingDrawableSectionView)(Object)collector;
    }

    @Override
    public boolean ringworld$hasCompiledSectionsInsideProxyHole(RingGeometry geometry,
            Vec3 cameraPosition, int effectiveChunks, double baseProxyOpaqueFromBlocks) {
        return level == Minecraft.getInstance().level && ringworld$view != null
                && ringworld$view.ringworld$hasCompiledSectionsInsideProxyHole(
                        geometry, cameraPosition, effectiveChunks, baseProxyOpaqueFromBlocks);
    }
}
