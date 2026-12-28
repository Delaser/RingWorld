package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.world.RingChartShift;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LevelChunk.class)
abstract class ChartTickerMixin implements dev.ringworld.client.chart.ChartTickers {
    @Shadow @Final private Map<BlockPos, ?> tickersInLevel;

    @Override
    public void ringworld$shiftTickers(RingChartShift s) {
        ChartKeys.blocks(tickersInLevel, s);
    }
}
