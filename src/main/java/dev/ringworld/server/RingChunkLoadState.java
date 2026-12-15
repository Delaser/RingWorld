package dev.ringworld.server;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;

/** A vanilla deserializer setter is initialization only for an intact, current record. */
public final class RingChunkLoadState {
    private RingChunkLoadState() { }

    public static boolean initializing(ChunkAccess chunk, ChunkStatus status, ChunkPos expected,
                                       CompoundTag source) {
        return !chunk.isUnsaved()
                && (chunk.getClass() == LevelChunk.class || chunk.getClass() == ProtoChunk.class)
                && chunk.getPos().equals(expected)
                && chunk.getBelowZeroRetrogen() == null
                && current(source, expected, chunk.getMinSection(), status.toString(),
                        SharedConstants.getCurrentVersion().getDataVersion().getVersion());
    }

    static boolean current(CompoundTag source, ChunkPos expected, int bottom, String status, int version) {
        return source.getInt("DataVersion") == version
                && source.contains("xPos", Tag.TAG_INT) && source.getInt("xPos") == expected.x
                && source.contains("zPos", Tag.TAG_INT) && source.getInt("zPos") == expected.z
                && source.contains("yPos", Tag.TAG_INT) && source.getInt("yPos") == bottom
                && source.getString("Status").equals(status)
                && source.contains("sections", Tag.TAG_LIST)
                && source.contains("structures", Tag.TAG_COMPOUND)
                && source.contains("Heightmaps", Tag.TAG_COMPOUND)
                && !source.getBoolean("shouldSave") && !source.contains("UpgradeData")
                && !source.contains("below_zero_retrogen") && !source.contains("blending_data");
    }
}
