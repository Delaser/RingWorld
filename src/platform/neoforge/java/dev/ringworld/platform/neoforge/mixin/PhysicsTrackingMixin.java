package dev.ringworld.platform.neoforge.mixin;

import dev.ringworld.platform.neoforge.PhysicsPlotAdapter;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Keep the provider's 3D tracking radius and include the closest periodic image. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem", remap = false)
abstract class PhysicsTrackingMixin {
    @ModifyArg(method = "shouldLoad", at = @At(value = "INVOKE",
            target = "Lorg/joml/Vector3dc;distanceSquared(DDD)D"), index = 0, require = 0)
    private double ringworld$observerX(double x, @Local(argsOnly = true) Player player,
                                       @Local(argsOnly = true) Vector3dc point) {
        if (!PhysicsPlotAdapter.active() || !(player.level() instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD || !RingWorldServer.periodic(level)) return x;
        return RingWorldServer.geometryFor(level).nearestImageX(x, point.x());
    }
}
