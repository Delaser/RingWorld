package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingEntityTracking;
import java.util.List;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerEntity.class)
abstract class PassengerSnapshotMixin {
    @Shadow private List<Entity> lastPassengers;

    // Versions that send the complete snapshot to all tracking clients have
    // no such predicate. Keep both the tracking set and outer filters intact.
    @ModifyReturnValue(method = "lambda$sendChanges$0(Ljava/util/List;Lnet/minecraft/server/level/ServerPlayer;)Z",
            at = @At("RETURN"), require = 0, allow = 1)
    private boolean ringworld$finishMultipleSeatChanges(boolean include, List<Entity> current, ServerPlayer player) {
        return include || RingWorldServer.periodic(player.level())
                && RingEntityTracking.needsFinalSeats(lastPassengers, current, player);
    }
}
