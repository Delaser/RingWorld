package dev.ringworld.client.mixin.chart;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Mixin(InterpolationHandler.class)
abstract class ChartInterpolationMixin implements ChartParticipant {
    @Shadow private Vec3 previousTickPosition;
    @Unique private ChartParticipant ringworld$target;

    // The target type is private. Keep the same instance and countdown, without
    // invoking interpolateTo, which restarts the motion and fires a callback.
    @ModifyExpressionValue(method = "<init>(Lnet/minecraft/world/entity/Entity;ILjava/util/function/Consumer;)V",
            at = @At(value = "NEW",
                target = "(ILnet/minecraft/world/phys/Vec3;FF)Lnet/minecraft/world/entity/InterpolationHandler$InterpolationData;"))
    @Coerce
    private Object ringworld$rememberTarget(@Coerce Object target) {
        ringworld$target = (ChartParticipant) target;
        return target;
    }

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        if (previousTickPosition != null) previousTickPosition = previousTickPosition.add(s.dx(), 0, s.dz());
        ringworld$target.ringworld$shiftChart(s);
    }
}
