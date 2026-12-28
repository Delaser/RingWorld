package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.world.RingTrackSpace;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keep the ownership anchors authoritative while deriving yaw and client placement in one image. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.entity.Carriage$DimensionalCarriageEntity",
        "com.simibubi.create.content.trains.entity.Carriage$DimensionalCarriageEntity"
}, remap = false)
abstract class RailAlignmentMixin {
    @ModifyVariable(method = "alignEntity", at = @At("STORE"), ordinal = 1, require = 0)
    private Vec3 ringworld$localHeading(Vec3 trailing, @Coerce Object carriage, @Local(ordinal = 0) Vec3 lead) {
        if (lead == null || trailing == null || !(carriage instanceof Entity entity)) return trailing;
        return RingTrackSpace.endpoint(RingTrackSpace.geometry(entity.level().dimension()), lead, trailing);
    }

    @WrapOperation(method = "alignEntity", at = {
            @At(value = "INVOKE", target = "Lcom/zurrtum/create/content/trains/entity/CarriageContraptionEntity;setPos(Lnet/minecraft/world/phys/Vec3;)V"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;setPos(Lnet/minecraft/world/phys/Vec3;)V")
    }, require = 0)
    private void ringworld$graphPosition(@Coerce Entity entity, Vec3 position, Operation<Void> original) {
        if (entity.level().isClientSide())
            position = RingTrackSpace.endpoint(RingTrackSpace.geometry(entity.level().dimension()), entity.position(), position);
        original.call(entity, position);
    }
}
