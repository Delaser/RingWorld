package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingBlockCoordinates;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Test block centres in the same intrinsic chart as the adhesive's selection box. */
@Mixin(value = SuperGlueEntity.class, remap = false)
abstract class GlueBoundsMixin {
    @ModifyVariable(method = "contains", at = @At("HEAD"), argsOnly = true)
    private BlockPos ringworld$nearOwner(BlockPos position) {
        Entity glue = (Entity) (Object) this;
        if (!(glue.level() instanceof ServerLevel level) || !RingWorldServer.periodic(level)) return position;
        return RingBlockCoordinates.nearestImageBlockPos(position, glue.getX(), glue.getZ(),
                RingWorldServer.geometryFor(level));
    }
}
