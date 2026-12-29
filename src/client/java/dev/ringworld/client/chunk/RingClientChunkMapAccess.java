package dev.ringworld.client.chunk;

/** Operations added to vanilla's private ClientChunkMap implementation. */
public interface RingClientChunkMapAccess {
    int ringworld$centerChunkX();
    int ringworld$centerChunkZ();
    boolean ringworld$accepts(int x, int z);
    void ringworld$clearAllChunks();
}
