package dev.ringworld.server;

import net.minecraft.world.level.ChunkPos;

/** Per-world circumference in chunks, published to asynchronous C2ME workers. */
public interface C2meRingPeriod {
    int ringworld$period();
    void ringworld$setPeriod(int chunks);

    default int ringworld$canonicalX(int x) {
        int period = ringworld$period();
        return period > 0 ? Math.floorMod(x, period) : x;
    }

    default ChunkPos ringworld$canonical(ChunkPos pos) {
        int x = ringworld$canonicalX(pos.x());
        return x == pos.x() ? pos : new ChunkPos(x, pos.z());
    }
}
