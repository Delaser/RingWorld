package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(NewMinecartBehavior.class)
abstract class ChartCartMixin implements ChartParticipant {
    @Shadow private int cachedLerpDelay;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        NewMinecartBehavior cart = (NewMinecartBehavior) (Object) this;
        cart.oldLerp = ringworld$step(cart.oldLerp, s);
        cart.lerpSteps.replaceAll(step -> ringworld$step(step, s));
        cart.currentLerpSteps.replaceAll(step -> ringworld$step(step, s));
        cachedLerpDelay = Integer.MIN_VALUE;
    }

    @Unique
    private static NewMinecartBehavior.MinecartStep ringworld$step(NewMinecartBehavior.MinecartStep step,
                                                                  RingChartShift s) {
        return new NewMinecartBehavior.MinecartStep(step.position().add(s.dx(), 0, s.dz()),
                step.movement(), step.yRot(), step.xRot(), step.weight());
    }
}
