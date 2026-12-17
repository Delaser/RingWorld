package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.LegacyTerrainShaders;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.SodiumTerrainPipeline", remap = false)
abstract class IrisTerrainProgramMixin {
    @Inject(method = {"getTerrainSolidVertexShaderSource", "getTerrainCutoutVertexShaderSource",
            "getTranslucentVertexShaderSource"}, at = @At("RETURN"), cancellable = true)
    private void ringworld$curveTerrain(CallbackInfoReturnable<Optional<String>> cir) {
        Optional<String> source = cir.getReturnValue();
        if (source.isEmpty()) return;
        String curved = LegacyTerrainShaders.iris(source.get());
        if (curved != source.get()) cir.setReturnValue(Optional.of(curved));
    }
}
