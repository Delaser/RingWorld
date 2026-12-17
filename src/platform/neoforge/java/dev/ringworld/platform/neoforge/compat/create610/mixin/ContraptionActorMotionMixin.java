package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keep the velocity used by directional actors local across a chart change. */
@Mixin(targets = "com.simibubi.create.content.contraptions.AbstractContraptionEntity", remap = false)
abstract class ContraptionActorMotionMixin {
    // Both supported versions use this vector only for current - previous. The visited
    // block and the position stored by tickActors stay in the original chart.
    @ModifyVariable(method = "shouldActorTrigger", at = @At("HEAD"), argsOnly = true,
            ordinal = 0, require = 1, allow = 1)
    private Vec3 ringworld$localSample(Vec3 current, MovementContext actor) {
        return RingWorldServer.nearestServerPosition(actor.world, current, actor.position);
    }
}
