package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumAirGraph;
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
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumAirManagerMixin {
    @Shadow @Final private ClientLevel level;
    @Shadow @Final private Long2ReferenceMap<Object> sectionByPosition;

    @Inject(method = "onChunkRemoved", at = @At("HEAD"))
    private void ringworld$moveAir(int x, int z, CallbackInfo ci) {
        var air = SodiumAirGraph.current(level);
        if (air != null) air.translate(MethodHandles.lookup(), this, level, sectionByPosition, x, z);
    }
}
