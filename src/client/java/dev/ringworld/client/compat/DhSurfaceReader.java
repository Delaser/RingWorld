package dev.ringworld.client.compat;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingSurfaceLod;
import dev.ringworld.world.RingTerrainAtlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.BitSet;

final class DhSurfaceReader extends Thread {
    private final IDhApiLevelWrapper level;
    private final RingTerrainAtlas building;
    volatile RingTerrainAtlas ready;
    private volatile boolean cancelled;

    void cancelRead() {
        cancelled = true;
        interrupt(); // Wake the retry delay, even when DH consumed an earlier interrupt.
    }

    DhSurfaceReader(IDhApiLevelWrapper level, RingTerrainAtlas source) {
        super("RingWorld DH surface reader");
        setDaemon(true);
        this.level = level;
        building = new RingTerrainAtlas(source.geometry(), source.worldHash(), source.sampleStep());
    }

    public void run() {
        var geometry = building.geometry();
        int across = geometry.widthChunks();
        int total = across * geometry.circumferenceChunks();
        var complete = new BitSet(total);
        try {
            while (!cancelled) {
                int before = complete.cardinality();
                // A new cache per pass lets a subsequent pass see newly generated sections.
                var repo = DhApi.Delayed.terrainRepo;
                try (var cache = repo.createSoftCache()) {
                    int checked = 0;
                    for (int i = complete.nextClearBit(0);
                            i < total && !cancelled;
                            i = complete.nextClearBit(i + 1)) {
                        int cx = i / across, cz = geometry.minChunkZ() + i % across;
                        // Release DH's decoded section data in small batches, including on sparse
                        // retries.
                        if (checked == 128) {
                            cache.clear();
                            checked = 0;
                            Thread.sleep(2);
                        }
                        checked++;
                        // A complete chunk must have its first column. Avoid decoding all 256 on a
                        // miss.
                        int firstZ = Math.max(cz * 16, geometry.minWidthZ());
                        var first = repo.getColumnDataAtBlockPos(level, cx * 16, firstZ, cache);
                        if (!first.success || first.payload == null || first.payload.length == 0)
                            continue;
                        var result = repo.getAllTerrainDataAtChunkPos(level, cx, cz, cache);
                        if (result.success && readChunk(building, cx, cz, result.payload)) complete.set(i);
                    }
                } catch (RuntimeException failure) {
                    if (cancelled) return;
                    RingWorldMod.LOGGER.warn(
                            "Distant Horizons terrain read failed, retrying", failure);
                    Thread.sleep(8000);
                    continue;
                }
                if (cancelled) return;
                int count = complete.cardinality();
                if (count == total && building.isComplete()) {
                    RingWorldMod.LOGGER.info(
                            "Distant Horizons terrain ready: {}/{} ring chunks, {} surface samples",
                            count,
                            total,
                            building.presentCount());
                    ready = building;
                    return;
                }
                Thread.sleep(count == before ? 8000 : 2000);
            }
        } catch (InterruptedException ignored) {
            interrupt();
        }
    }

    static boolean readChunk(RingTerrainAtlas building, int cx, int cz, DhApiTerrainDataPoint[][][] chunk) {
        if (chunk == null || chunk.length != 16) return false;
        int step = building.sampleStep();
        var geometry = building.geometry();
        int fromZ = Math.max(0, geometry.minWidthZ() - cz * 16);
        int untilZ = Math.min(16, geometry.maxWidthZ() + 1 - cz * 16);
        for (int x = step / 2; x < 16; x += step) {
            if (chunk[x] == null || chunk[x].length != 16) return false;
            for (int z = fromZ; z < untilZ; z++) {
                if (Math.floorMod(cz * 16 + z - geometry.minWidthZ(), step) != step / 2) continue;
                var spans = chunk[x][z];
                if (spans == null || spans.length == 0) return false;
                DhApiTerrainDataPoint roof = null;
                for (var span : spans) {
                    if (span != null
                            && span.blockStateWrapper != null
                            && !span.blockStateWrapper.isAir()
                            && (roof == null || span.topYBlockPos > roof.topYBlockPos)) roof = span;
                }
                if (roof == null) return false;
                if (!(roof.blockStateWrapper.getWrappedMcObject() instanceof BlockState state))
                    return false;
                int bx = cx * 16 + x, bz = cz * 16 + z;
                boolean water = state.getFluidState().is(FluidTags.WATER);
                int rgb = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
                Object wrapped =
                        roof.biomeWrapper == null ? null : roof.biomeWrapper.getWrappedMcObject();
                if (wrapped instanceof Holder<?> holder) wrapped = holder.value();
                if (wrapped instanceof Biome biome) {
                    if (water)
                        rgb = RingSurfaceLod.applyTextureLuminance(biome.getWaterColor(), .58);
                    else if (state.is(BlockTags.LEAVES))
                        rgb = RingSurfaceLod.applyTextureLuminance(biome.getFoliageColor(), .55);
                    else if (state.is(Blocks.GRASS_BLOCK))
                        rgb =
                                RingSurfaceLod.applyTextureLuminance(
                                        biome.getGrassColor(bx, bz), .58);
                }
                building.putBlockSample(
                        bx, bz, roof.topYBlockPos, rgb, roof.blockLightLevel, rgb, water ? 15 : 0);
            }
        }
        return true;
    }
}
