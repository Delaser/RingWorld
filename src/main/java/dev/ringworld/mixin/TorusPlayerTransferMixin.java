package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class TorusPlayerTransferMixin {
    /**
     * ServerPlayer survives a dimension transfer. Its supporting block belongs
     * to the old level and the first movement tick would synchronously read
     * that position in the new level, potentially far outside the arrival area.
     * Forget only that cached position. Vanilla resolves the new floor without
     * changing velocity, grounded state or the portal timer.
     */
    @Inject(method = "setServerLevel", at = @At("HEAD"))
    private void ringworld$forgetOldFloor(ServerLevel destination, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        var source = player.level().dimension();
        var target = destination.dimension();
        if ((source == Level.OVERWORLD && target == Level.NETHER
                || source == Level.NETHER && target == Level.OVERWORLD)
                && RingNether.geometry(destination.getServer()) != null) {
            player.mainSupportingBlockPos = Optional.empty();
        }
    }
}
