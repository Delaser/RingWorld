package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ringworld.client.render.IrisTerrainProgram;
import dev.ringworld.client.render.RingShaderContract;
import java.util.EnumMap;
import java.util.Map;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.pipeline.programs.ShaderCreator;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ShaderCreator.class, remap = false)
abstract class IrisPackTerrainProjection {
    @ModifyVariable(method = "link", at = @At("HEAD"), argsOnly = true, ordinal = 1, remap = false)
    private static String ringworld$curve(String vertex,
            @Local(argsOnly = true, ordinal = 0) String name,
            @Local(argsOnly = true, ordinal = 2) String geometry,
            @Local(argsOnly = true, ordinal = 3) String control,
            @Local(argsOnly = true, ordinal = 4) String evaluation,
            @Local(argsOnly = true, ordinal = 5) LocalRef<String> fragment) {
        var program = IrisTerrainProgram.read(vertex, name);
        if (program == null) return vertex;
        String projection = program.projection();
        String curved = program.curve(RingShaderContract.packProjection(projection));
        if (geometry != null || control != null || evaluation != null) return curved;
        var pair = IrisTerrainProgram.coverage(name, curved, fragment.get());
        if (pair == null) return curved;
        fragment.set(pair.fragment());
        return pair.vertex();
    }
}

// Iris 1.12 supplies the complete map before shader construction, replacing the GL linker.
@Mixin(value = ExtendedShader.class, remap = false)
abstract class IrisPhaseProjection {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static Map<PatchShaderType, String> ringworld$stages(
            Map<PatchShaderType, String> stages, @Local(argsOnly = true) String name) {
        var program = IrisTerrainProgram.read(stages.get(PatchShaderType.VERTEX), name);
        if (program == null) return stages;
        var vertex = program.curve(RingShaderContract.packProjection(program.projection()));
        var copy = new EnumMap<>(stages);
        if (stages.get(PatchShaderType.GEOMETRY) == null
                && stages.get(PatchShaderType.TESS_CONTROL) == null && stages.get(PatchShaderType.TESS_EVAL) == null) {
            var pair = IrisTerrainProgram.coverage(name, vertex, stages.get(PatchShaderType.FRAGMENT));
            if (pair != null) {
                vertex = pair.vertex();
                copy.put(PatchShaderType.FRAGMENT, pair.fragment());
            }
        }
        copy.put(PatchShaderType.VERTEX, vertex);
        return copy;
    }
}
