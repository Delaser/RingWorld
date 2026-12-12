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

/** Custom spawn packets can bypass the vanilla add-entity packet mapping. */
@Mixin(ClientLevel.class)
abstract class ClientEntitySpawnChartMixin {
    @Inject(method = "putNonPlayerEntity", at = @At("HEAD"))
    private void ringworld$chartBeforeRegistration(int id, Entity entity, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != (Object) this || client.player == null
                || client.level.dimension() != Level.OVERWORLD || entity.level() != client.level) return;
        var geometry = ClientRingState.geometry();
        if (geometry == null) return;
        double x = geometry.nearestImageX(entity.getX(), client.player.getX());
        if (x == entity.getX()) return;

        // Register in a ticking section and decode subsequent relative moves in the same chart.
        entity.setPos(x, entity.getY(), entity.getZ());
        entity.setOldPosAndRot();
        entity.syncPacketPositionCodec(x, entity.getY(), entity.getZ());
    }
}
