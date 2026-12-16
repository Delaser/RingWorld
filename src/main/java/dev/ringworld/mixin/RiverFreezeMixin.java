package dev.ringworld.mixin;

import dev.ringworld.world.RingRiverWater;
import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep weather from closing the new river. Placed blocks and generation use other paths. */
@Mixin(Biome.class)
abstract class RiverFreezeMixin {
    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("RETURN"), cancellable = true)
    private void ringworld$keepLaneOpen(LevelReader reader, BlockPos pos, CallbackInfoReturnable<Boolean> ci) {
        if (!ci.getReturnValueZ() || !(reader instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD || pos.getY() != level.getSeaLevel() - 1) return;
        var source = level.getChunkSource();
        if (!(source.getGenerator() instanceof RingWorldGeneratorAccess access)
                || access.ringworld$getGeometry() == null
                || !access.ringworld$getGenerationSettings().valleyRiver()) return;
        var field = access.ringworld$riverField(source.randomState());
        if (RingRiverWater.inLane(pos.getZ() - field.riverCenterZ(pos.getX()))) ci.setReturnValue(false);
    }
}
