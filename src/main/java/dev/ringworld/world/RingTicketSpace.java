package dev.ringworld.world;

import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Raw ticket APIs can be called without going through the server chunk cache. */
public interface RingTicketSpace {
    void ringworld$bindTicketWorld(ServerLevel world);

    static long canonical(ServerLevel world, long packed) {
        if (world == null || !RingWorldServer.periodic(world)) return packed;
        RingGeometry ring = RingWorldServer.geometryFor(world);
        int x = ChunkPos.getX(packed);
        int z = ChunkPos.getZ(packed);
        if (x >= 0 && x < ring.circumferenceChunks() && !ring.toroidal()) return packed;
        if (ExternalChunkSpace.owns(world, ring, x, z)) return packed;
        return ChunkPos.asLong(RingChunkCoordinates.wrapChunkX(x, ring), ring.wrapChunkZ(z));
    }
}
