package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.client.compat.SodiumChartTracker;
import dev.ringworld.world.RingChartShift;
import dev.ringworld.world.RingChunkStatusTransfer;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTracker", remap = false)
abstract class SodiumChartMixin implements ChartParticipant, SodiumChartTracker.SecondaryBlocks {
    @Shadow @Final private Long2IntOpenHashMap chunkStatus;
    @Shadow public abstract void onChunkStatusAdded(int x, int z, int flags);
    @Shadow public abstract void onChunkStatusRemoved(int x, int z, int flags);

    @Override
    public void ringworld$addBlockData(int x, int z) {
        int added = SodiumChartTracker.missingBlockData(chunkStatus.get(ChunkPos.asLong(x, z)));
        if (added != 0) onChunkStatusAdded(x, z, added);
    }

    @Override
    public void ringworld$shiftChart(RingChartShift shift) {
        RingChunkStatusTransfer.move(chunkStatus, shift, this::onChunkStatusRemoved, this::onChunkStatusAdded);
    }
}
