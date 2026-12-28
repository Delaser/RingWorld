package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class ChartMeshMixin implements ChartParticipant {
    @Shadow private AABB bb;
    @Shadow @Final private BlockPos.MutableBlockPos[] relativeOrigins;
    @Shadow public abstract BlockPos getOrigin();

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        // A whole-grid translation leaves every vertex local to the same section.
        bb = bb.move(s.dx(), 0, s.dz());
        ((BlockPos.MutableBlockPos) getOrigin()).move(s.dx(), 0, s.dz());
        for (var origin : relativeOrigins) origin.move(s.dx(), 0, s.dz());
    }
}
