package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage")
abstract class ChartChunkStorageMixin implements ChartParticipant {
    @Shadow @Final private AtomicReferenceArray<LevelChunk> chunks;
    @Shadow private volatile int viewCenterX;
    @Shadow private volatile int viewCenterZ;
    @Shadow protected abstract int getIndex(int x, int z);
    @Shadow @Final private LongOpenHashSet[] addedEmptySections;
    @Shadow @Final private LongOpenHashSet[] removedEmptySections;
    @Shadow @Final private LongOpenHashSet[] addedLoadedChunks;
    @Shadow @Final private LongOpenHashSet[] removedLoadedChunks;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        // Do not call replace/drop: the same chunks, block entities and tickers stay live.
        LevelChunk[] moved = new LevelChunk[chunks.length()];
        for (int i = 0; i < chunks.length(); ++i) {
            LevelChunk chunk = chunks.get(i);
            if (chunk == null) continue;
            ChartParticipant.shift(chunk, s);
            ChunkPos pos = chunk.getPos();
            moved[getIndex(pos.x(), pos.z())] = chunk;
        }
        viewCenterX += s.chunkX();
        viewCenterZ += s.chunkZ();
        for (int i = 0; i < moved.length; ++i) chunks.set(i, moved[i]);
        for (LongOpenHashSet set : addedEmptySections) ChartKeys.sections(set, s);
        for (LongOpenHashSet set : removedEmptySections) ChartKeys.sections(set, s);
        for (LongOpenHashSet set : addedLoadedChunks) ChartKeys.chunks(set, s);
        for (LongOpenHashSet set : removedLoadedChunks) ChartKeys.chunks(set, s);
    }
}
