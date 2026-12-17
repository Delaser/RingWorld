package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ringworld.client.compat.LegacyTerrainShaders;
import java.util.EnumMap;
import java.util.Map;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.SodiumPrograms", remap = false)
abstract class IrisTerrainProgramMixin {
    @ModifyReturnValue(method = "transformShaders", at = @At("RETURN"), require = 0)
    private Map<PatchShaderType, String> ringworld$curveTerrain(Map<PatchShaderType, String> stages) {
        if (stages == null) return null;
        String vertex = stages.get(PatchShaderType.VERTEX);
        String curved = LegacyTerrainShaders.iris(vertex);
        if (curved == vertex) return stages;
        var replacement = new EnumMap<PatchShaderType, String>(PatchShaderType.class);
        replacement.putAll(stages);
        replacement.put(PatchShaderType.VERTEX, curved);
        return replacement;
    }
}
