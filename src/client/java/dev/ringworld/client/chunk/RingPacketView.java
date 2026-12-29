package dev.ringworld.client.chunk;

import dev.ringworld.world.RingCameraSpace;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Map both axes to one owner. Centre announcements always belong to the primary cache. */
public record RingPacketView(int x, int z) {
    public static RingPacketView payload(Minecraft client, RingGeometry ring, int x, int z) {
        var body = client.player.chunkPosition();
        var primary = new RingPacketView(body.x, body.z);
        var eye = client.getCameraEntity();
        if (!(eye instanceof RingCameraSpace.Secondary) || eye.level() != client.level || eye.isRemoved())
            return primary;
        var storage = RingClientChunkMaps.get(client.level.getChunkSource());
        var pos = eye.chunkPosition();
        return primary.owner(ring, x, z, storage, new RingPacketView(pos.x, pos.z));
    }

    RingPacketView owner(RingGeometry ring, int rawX, int rawZ,
                         RingClientChunkMapAccess storage, RingPacketView secondary) {
        if (storage == null) return this;
        int px = chunkX(ring, rawX);
        int pz = chunkZ(ring, rawZ);
        return storage.ringworld$accepts(px, pz) ? this : secondary;
    }

    public int chunkX(RingGeometry ring, int rawX) {
        return RingChunkCoordinates.nearestImageChunkX(rawX, x, ring);
    }

    public int chunkZ(RingGeometry ring, int rawZ) {
        return ring.nearestChunkZ(rawZ, z);
    }

    public BlockPos block(RingGeometry ring, BlockPos raw) {
        int bx = (chunkX(ring, raw.getX() >> 4) << 4) | (raw.getX() & 15);
        int bz = (chunkZ(ring, raw.getZ() >> 4) << 4) | (raw.getZ() & 15);
        return bx == raw.getX() && bz == raw.getZ() ? raw : new BlockPos(bx, raw.getY(), bz);
    }
}
