package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/** Optional maintenance pass. Only the owner tick applies colours or advances the cursor. */
final class RingAtlasRecolour {
    private final RingGeometry geometry;
    private final LevelHeightAccessor height;
    private static final Codec<PalettedContainer<BlockState>> STATES = PalettedContainer.codecRW(
            Block.BLOCK_STATE_REGISTRY, BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES,
            Blocks.AIR.defaultBlockState());
    private final Registry<Biome> biomes;
    private final Codec<PalettedContainerRO<Holder<Biome>>> biomePalette;
    private final int total;
    private int scanned, changed, skipped, errors;
    private CompletableFuture<ProtoChunk> pending;
    private ChunkPos pendingPos;
    private boolean loadedSinceRead;

    RingAtlasRecolour(ServerLevel world, RingGeometry geometry) {
        this.geometry = geometry;
        this.total = Math.multiplyExact(geometry.circumferenceChunks(), geometry.widthChunks());
        this.height = LevelHeightAccessor.create(world.getMinBuildHeight(), world.getHeight());
        this.biomes = world.registryAccess().registryOrThrow(Registries.BIOME);
        this.biomePalette = PalettedContainer.codecRO(biomes.asHolderIdMap(), biomes.holderByNameCodec(),
                PalettedContainer.Strategy.SECTION_BIOMES, biomes.getHolderOrThrow(Biomes.PLAINS));
    }

    boolean complete() { return scanned == total; }

    String status() {
        return "recolour " + (complete() ? "complete" : "running") + ", " + scanned + "/" + total
                + " chunks checked, " + changed + " changed, " + skipped + " skipped, " + errors + " failed";
    }

    void onLoad(ChunkPos pos) {
        if (pos.equals(pendingPos)) loadedSinceRead = true;
    }

    void tick(ServerLevel world, Predicate<ChunkAccess> apply) {
        if (complete() || (pending != null && !pending.isDone())) return;
        ChunkPos pos = new ChunkPos(scanned % geometry.circumferenceChunks(),
                geometry.minChunkZ() + scanned / geometry.circumferenceChunks());
        try {
            ChunkAccess chunk = world.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null && pending == null) {
                pendingPos = pos;
                loadedSinceRead = false;
                pending = world.getChunkSource().chunkMap.read(pos).thenApplyAsync(
                        tag -> tag.map(nbt -> decode(pos, nbt)).orElse(null));
                return;
            }
            // A live chunk wins. Never replay an older disk snapshot over a visit or edit.
            if (chunk == null && !loadedSinceRead) chunk = pending.join();
            if (chunk == null) skipped++;
            else if (apply.test(chunk)) changed++;
        } catch (RuntimeException ex) {
            if (errors++ == 0) RingWorldMod.LOGGER.warn("Could not recolour Atlas chunk {}", pos, ex);
        }
        scanned++;
        pending = null;
        pendingPos = null;
        if (complete()) RingWorldMod.LOGGER.info("RingWorld Atlas {}", status());
    }

    /** Detached sections only. No chunk tickets, level registration, POI, block entities or lighting. */
    private ProtoChunk decode(ChunkPos pos, CompoundTag nbt) {
        if (nbt.getInt("DataVersion") != SharedConstants.getCurrentVersion().getDataVersion().getVersion()
                || !nbt.contains("xPos", Tag.TAG_INT) || nbt.getInt("xPos") != pos.x
                || !nbt.contains("zPos", Tag.TAG_INT) || nbt.getInt("zPos") != pos.z
                || !"minecraft:full".equals(nbt.getString("Status"))) return null;
        long[] heights = nbt.getCompound("Heightmaps").getLongArray("WORLD_SURFACE");
        int perLong = 64 / Mth.ceillog2(height.getHeight() + 1);
        if (heights.length != Math.ceilDiv(256, perLong)) return null;
        if (!nbt.contains("sections", Tag.TAG_LIST)) return null;
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, biomes, null);
        var sections = nbt.getList("sections", Tag.TAG_COMPOUND);
        var decoded = new java.util.BitSet();
        for (int n = 0; n < sections.size(); n++) {
            var section = sections.getCompound(n);
            if (!section.contains("Y", Tag.TAG_BYTE)) return null;
            int index = height.getSectionIndexFromSectionY(section.getByte("Y"));
            if (index < 0 || index >= height.getSectionsCount()) continue;
            if (decoded.get(index)) return null;
            if (!section.contains("block_states", Tag.TAG_COMPOUND) || !section.contains("biomes", Tag.TAG_COMPOUND)) return null;
            var blocks = STATES.parse(NbtOps.INSTANCE, section.get("block_states")).result();
            var palette = biomePalette.parse(NbtOps.INSTANCE, section.get("biomes")).result();
            if (blocks.isEmpty() || palette.isEmpty()) return null;
            chunk.getSections()[index] = new LevelChunkSection(blocks.get(), palette.get());
            decoded.set(index);
        }
        if (decoded.cardinality() != height.getSectionsCount()) return null;
        chunk.setHeightmap(Heightmap.Types.WORLD_SURFACE, heights);
        chunk.setPersistedStatus(ChunkStatus.FULL);
        return chunk;
    }
}
