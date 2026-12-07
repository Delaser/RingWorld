package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.FlywheelProjectionFrame;
import dev.ringworld.client.compat.FlywheelEntityEmbeddings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.gl.shader.GlProgram", remap = false)
abstract class FlywheelProgramMixin implements FlywheelEntityEmbeddings.Program {
    @Shadow public abstract int getUniformLocation(String name);
    @Unique private long ringworld$revision = -1;

    @Inject(method = "bind", at = @At("RETURN"))
    private void ringworld$publishProjection(CallbackInfo ci) {
        long frame = FlywheelProjectionFrame.revision();
        if (ringworld$revision == frame) return;
        ringworld$revision = frame;
        int layout = getUniformLocation("RingWorldLayout");
        if (layout >= 0) {
            FlywheelProjectionFrame.upload(layout, getUniformLocation("RingWorldVertical"),
                    getUniformLocation("RingWorldDistortion"));
        }
    }
}
