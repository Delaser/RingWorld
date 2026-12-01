package dev.ringworld.server;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasSectionDecoderTest {
    private static RingAtlasSectionDecoder decoder;
    private static ChunkPos pos;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var biomes = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable());
        var plains = new Biome.BiomeBuilder().temperature(0.7F).downfall(0.4F)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0)
                        .waterFogColor(0).skyColor(0).build())
                .generationSettings(BiomeGenerationSettings.EMPTY).mobSpawnSettings(MobSpawnSettings.EMPTY).build();
        biomes.register(Biomes.PLAINS, plains, Lifecycle.stable());
        decoder = new RingAtlasSectionDecoder(LevelHeightAccessor.create(-16, 32), biomes.freeze());
        pos = new ChunkPos(3, -2);
    }

    private static CompoundTag section(int y) {
        var section = new CompoundTag();
        section.putByte("Y", (byte) y);
        var states = new CompoundTag();
        var palette = new ListTag();
        for (String id : new String[]{"minecraft:stone", "minecraft:gold_block"}) {
            var state = new CompoundTag();
            state.putString("Name", id);
            palette.add(state);
        }
        states.put("palette", palette);
        long[] data = new long[256];
        data[0] = 1L << 8; // X=2, Y=0, Z=0, four bits per entry.
        states.putLongArray("data", data);
        section.put("block_states", states);
        var biomes = new CompoundTag();
        var names = new ListTag();
        names.add(StringTag.valueOf("minecraft:plains"));
        biomes.put("palette", names);
        section.put("biomes", biomes);
        return section;
    }

    private static CompoundTag saved() {
        var tag = new CompoundTag();
        tag.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        tag.putInt("xPos", pos.x);
        tag.putInt("zPos", pos.z);
        tag.putString("Status", "minecraft:full");
        var sections = new ListTag();
        sections.add(section(0));
        sections.add(section(-1));
        tag.put("sections", sections);
        var heightmaps = new CompoundTag();
        long[] data = new long[26]; // Ten six-bit entries per long for height=32.
        data[1] = 19L;
        heightmaps.putLongArray("WORLD_SURFACE", data);
        tag.put("Heightmaps", heightmaps);
        return tag;
    }

    @Test
    void decodesSignedSectionYLocalBlockIndicesBiomeAndNonStraddlingHeightmap() {
        var chunk = decoder.decode(pos, saved());
        assertNotNull(chunk);
        assertEquals(ChunkStatus.FULL, chunk.getStatus());
        var origin = new BlockPos(pos.getMinBlockX(), -16, pos.getMinBlockZ());
        assertTrue(chunk.getBlockState(origin.east(2)).is(Blocks.GOLD_BLOCK));
        assertTrue(chunk.getBlockState(origin.east()).is(Blocks.STONE));
        assertTrue(chunk.getBlockState(origin.above(16).east(2)).is(Blocks.GOLD_BLOCK));
        assertTrue(chunk.getNoiseBiome(pos.x * 4, -4, pos.z * 4).is(Biomes.PLAINS));
        assertEquals(2, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 10, 0));
    }

    @Test
    void excludesPartialForeignOrOldChunks() {
        var tag = saved();
        assertNull(decoder.decode(new ChunkPos(pos.x, pos.z + 1), tag));
        tag.putString("Status", "minecraft:noise");
        assertNull(decoder.decode(pos, tag));
        tag.putString("Status", "minecraft:full");
        tag.putInt("DataVersion", 1);
        assertNull(decoder.decode(pos, tag));
    }

    @Test
    void rejectsMissingDuplicateOrMalformedSectionsAndShortHeightmap() {
        var tag = saved();
        var sections = tag.getList("sections", Tag.TAG_COMPOUND);
        sections.remove(0);
        assertNull(decoder.decode(pos, tag));
        sections.add(section(-1));
        assertNull(decoder.decode(pos, tag));
        sections.getCompound(1).putByte("Y", (byte) 0);
        sections.getCompound(1).remove("biomes");
        assertNull(decoder.decode(pos, tag));
        tag = saved();
        tag.getCompound("Heightmaps").putLongArray("WORLD_SURFACE", new long[25]);
        assertNull(decoder.decode(pos, tag));
    }
}
