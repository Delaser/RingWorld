package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.FlywheelEntityEmbeddings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.EngineImpl$VisualizationContextImpl", remap = false)
abstract class FlywheelRootEmbeddingMixin {
    @Inject(method = "createEmbedding", at = @At("RETURN"))
    private void ringworld$recordOwner(CallbackInfoReturnable<?> ci) {
        FlywheelEntityEmbeddings.attachRoot(this, ci.getReturnValue());
    }
}
