package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import dev.ringworld.client.chart.ChartHistory;
import dev.ringworld.world.RingChartShift;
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
        if (geometry == null || dev.ringworld.world.ExternalChunkSpace.owns(client.level, geometry, entity.blockPosition())) return;
        // Keep the original mod packet intact. Shift the decoded pose, box and codec together.
        RingChartShift shift = RingChartShift.forSpawn(geometry, entity.getX(), entity.getZ(),
                client.player.getX(), client.player.getZ());
        if (shift != RingChartShift.NONE) ((ChartHistory) entity).ringworld$shiftHistory(shift);
    }
}
