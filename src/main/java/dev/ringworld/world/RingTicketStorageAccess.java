package dev.ringworld.world;

import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

/** Give each dimension's ticket store the same topology as its chunk manager. */
public interface RingTicketStorageAccess {
    void ringworld$bindTickets(RingGeometry geometry);

    static long canonical(long key, @Nullable RingGeometry geometry) {
        if (geometry == null || key == ChunkPos.INVALID_CHUNK_POS) return key;
        ChunkPos pos = ChunkPos.unpack(key);
        return ChunkPos.pack(RingChunkCoordinates.wrapChunkX(pos.x(), geometry), geometry.wrapChunkZ(pos.z()));
    }
}
