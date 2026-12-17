package dev.ringworld.client.mixin.compat;

import dev.ringworld.compat.create608.RingCreate608TrainGameplayFixture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opt-in packaged diagnostic, exercised only in isolated profiles. */
@Mixin(Minecraft.class)
abstract class TrainCourseMixin {
    @Inject(method = "runTick", at = @At("RETURN"))
    private void ringworld$afterDisplay(boolean render, CallbackInfo ci) {
        if (render) RingCreate608TrainGameplayFixture.instance().captureRenderedFrame((Minecraft)(Object)this);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ringworld$course(CallbackInfo ci) {
        Minecraft client = (Minecraft)(Object)this;
        var course = RingCreate608TrainGameplayFixture.instance();
        if (client.level != null && client.player != null) {
            course.tick(client);
            course.afterRender(client);
        }
    }
}
