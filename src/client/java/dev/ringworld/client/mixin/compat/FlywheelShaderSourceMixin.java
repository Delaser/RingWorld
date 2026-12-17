package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.FlywheelProjectionShaders;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.glsl.ShaderSources$SourceFinder", remap = false)
abstract class FlywheelShaderSourceMixin {
    @Unique private FlywheelProjectionShaders.Mode ringworld$mode;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ringworld$selectShaders(ResourceManager resources, CallbackInfo ci) {
        ringworld$mode = FlywheelProjectionShaders.select(resources);
        dev.ringworld.client.compat.FlywheelProjectionFrame.entityShaders(ringworld$mode == FlywheelProjectionShaders.Mode.ENTITY);
    }

    @ModifyArg(method = "readResource", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/backend/glsl/SourceFile;parse"),
            index = 2)
    private String ringworld$projectInstances(Function<?, ?> resolver, ResourceLocation name, String source) {
        return FlywheelProjectionShaders.patch(name, source, ringworld$mode);
    }
}
