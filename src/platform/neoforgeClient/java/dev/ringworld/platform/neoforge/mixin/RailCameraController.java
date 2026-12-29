package dev.ringworld.platform.neoforge.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Use the controller's current secondary storage, including after a view radius change. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.conductor.ConductorPossessionController", remap = false)
public interface RailCameraController {
    @Invoker("setRenderPosition")
    static void ringworld$setRenderPosition(Entity camera) {
        throw new AssertionError();
    }
}
