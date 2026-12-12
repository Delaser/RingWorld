package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * An actuator can rebuild its position from a saved anchor when it receives
 * an offset update. Keep that absolute result in the same presentation chart
 * as the client spawn and movement packets. Leave the anchor and offset intact.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.piston.LinearActuatorBlockEntity", remap = false)
abstract class LinearActuatorBlockEntityMixin {
    @ModifyVariable(method = "resetContraptionToOffset()V", at = @At("STORE"),
            ordinal = 0, require = 1, allow = 1)
    private Vec3 ringworld$presentActuatorPosition(Vec3 position) {
        Level level = ((BlockEntity) (Object) this).getLevel();
        if (level == null || !level.isClientSide || level.dimension() != Level.OVERWORLD) return position;
        Minecraft client = Minecraft.getInstance();
        if (client.level != level || client.player == null || client.player.level() != level) return position;
        var ring = ClientRingState.geometry();
        if (ring == null) return position;
        double x = ring.nearestImageX(position.x, client.player.getX());
        if (x == position.x) return position;
        if (Boolean.getBoolean("ringworld.reviewWorks")) {
            dev.ringworld.RingWorldMod.LOGGER.info("[works] actuator offset reset {} -> {}", position.x, x);
        }
        return new Vec3(x, position.y, position.z);
    }
}
