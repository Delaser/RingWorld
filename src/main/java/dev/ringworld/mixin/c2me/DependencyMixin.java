package dev.ringworld.mixin.c2me;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.C2meRingPeriod;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus", remap = false)
abstract class DependencyMixin {
    @ModifyExpressionValue(method = "relativeToAbsoluteDependencies", require = 1, allow = 1, at = {
            @At(value = "NEW", target = "net/minecraft/world/level/ChunkPos"),
            @At(value = "NEW", target = "net/minecraft/class_1923")})
    private static ChunkPos ringworld$dependency(ChunkPos absolute, @Coerce Object holder) {
        return ((C2meRingPeriod)holder).ringworld$canonical(absolute);
    }
}
