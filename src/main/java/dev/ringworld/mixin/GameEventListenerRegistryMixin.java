package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.EuclideanGameEventListenerRegistry;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EuclideanGameEventListenerRegistry.class)
abstract class GameEventListenerRegistryMixin {
    @Redirect(method = "getPostableListenerPosition", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"))
    private static double ringworld$listenerDistance(Vec3 listenerPos, Vec3 sourcePos,
            ServerLevel level, Vec3 source, GameEventListener listener) {
        if (level.dimension() != Level.OVERWORLD) return listenerPos.distanceToSqr(sourcePos);
        double x = RingWorldServer.geometryFor(level).nearestImageX(sourcePos.x, listenerPos.x);
        return listenerPos.distanceToSqr(x, sourcePos.y, sourcePos.z);
    }
}
