package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.EmbeddiumAirGraph;
import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import java.lang.invoke.MethodHandles;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class EmbeddiumAirManagerMixin {
    @Shadow @Final private ClientLevel world;
    @Shadow @Final private Long2ReferenceMap<Object> sectionByPosition;
    @Shadow public abstract void scheduleRebuild(int x, int y, int z, boolean important);

    @Inject(method = "onChunkRemoved", at = @At("HEAD"))
    private void ringworld$moveAir(int x, int z, CallbackInfo ci) {
        var air = EmbeddiumAirGraph.current(world);
        if (air != null) air.translate(MethodHandles.lookup(), this, world, sectionByPosition, x, z);
    }

    @Inject(method = "onChunkAdded", at = @At("HEAD"))
    private void ringworld$recheckAir(int x, int z, CallbackInfo ci) {
        var air = EmbeddiumAirGraph.current(world);
        if (air != null) air.recheck(world, x, z, this::scheduleRebuild);
    }
}
