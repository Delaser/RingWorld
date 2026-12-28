package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChunkAccess.class)
abstract class ChartChunkMixin implements ChartParticipant {
    @Shadow @Final @Mutable protected ChunkPos chunkPos;
    @Shadow @Final protected Map<BlockPos, BlockEntity> blockEntities;
    @Shadow @Final protected Map<BlockPos, CompoundTag> pendingBlockEntities;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        chunkPos = new ChunkPos(chunkPos.x() + s.chunkX(), chunkPos.z() + s.chunkZ());
        for (BlockEntity block : blockEntities.values()) ChartParticipant.shift(block, s);
        ChartKeys.blocks(blockEntities, s);
        ChartKeys.blocks(pendingBlockEntities, s);
        ((dev.ringworld.client.chart.ChartTickers) this).ringworld$shiftTickers(s);
    }
}
