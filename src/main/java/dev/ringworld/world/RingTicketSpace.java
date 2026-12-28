package dev.ringworld.world;

import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Raw ticket APIs can be called without going through the server chunk cache. */
public interface RingTicketSpace {
    void ringworld$bindTicketWorld(ServerLevel world);

    static long canonical(ServerLevel world, long packed) {
        if (packed == ChunkPos.INVALID_CHUNK_POS || world == null || !RingWorldServer.periodic(world)) return packed;
        return canonical(packed, RingWorldServer.geometryFor(world), world);
    }

    /** Use the bound graph's topology, including outside a distance-manager update. */
    static long canonical(long packed, RingGeometry ring, ServerLevel world) {
        if (ring == null || packed == ChunkPos.INVALID_CHUNK_POS) return packed;
        if (ExternalChunkSpace.owns(world, ring, ChunkPos.getX(packed), ChunkPos.getZ(packed))) return packed;
        return canonical(packed, ring);
    }

    static long canonical(long packed, RingGeometry ring) {
        if (packed == ChunkPos.INVALID_CHUNK_POS || ring == null) return packed;
        int x = ChunkPos.getX(packed);
        int z = ChunkPos.getZ(packed);
        if (x >= 0 && x < ring.circumferenceChunks() && !ring.toroidal()) return packed;
        return ChunkPos.asLong(RingChunkCoordinates.wrapChunkX(x, ring), ring.wrapChunkZ(z));
    }
}
