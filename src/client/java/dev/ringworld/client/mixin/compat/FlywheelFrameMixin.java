package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.FlywheelProjectionFrame;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.uniform.FrameUniforms", remap = false)
abstract class FlywheelFrameMixin {
    @ModifyArg(method = "update", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/api/visualization/VisualizationManager;getOrThrow"),
            index = 0)
    private static LevelAccessor ringworld$captureEngineLevel(LevelAccessor level) {
        FlywheelProjectionFrame.begin(level);
        return level;
    }
}
