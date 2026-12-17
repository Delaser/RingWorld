package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * On 1.20.1 the player and non-player spawn packets enter separate wrappers.
 * Map both before section registration so the entity, its previous pose and
 * the base for subsequent relative movement share the camera's chart.
 */
@Mixin(ClientLevel.class)
abstract class ClientEntitySpawnChartMixin {
    @Inject(method = "addEntity", at = @At("HEAD"))
    private void ringworld$chartBeforeRegistration(int id, Entity entity, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != (Object) this || client.player == null
                || entity == client.player || entity.level() != client.level) return;
        var geometry = ClientRingState.terrainGeometry();
        if (geometry == null) return;
        double x = geometry.nearestImageX(entity.getX(), client.player.getX());
        double z = geometry.nearestImageZ(entity.getZ(), client.player.getZ());
        if (x == entity.getX() && z == entity.getZ()) return;

        // Register in a ticking section and decode subsequent relative moves in the same chart.
        entity.setPos(x, entity.getY(), z);
        entity.setOldPosAndRot();
        entity.syncPacketPositionCodec(x, entity.getY(), z);
    }
}
