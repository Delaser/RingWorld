package dev.ringworld.client.chunk;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/**
 * Two packet boundaries for the same view. Resolve a new watch centre next
 * to the camera. Resolve its payload next to that installed centre, even
 * when the camera entity update is still in flight. Never cache either
 * reference across a dimension change, a chart shift or a storage resize.
 */
public record RingPacketView(double x, double z) {
    private static Entity eye(Minecraft client) {
        Entity camera = client.getCameraEntity();
        return camera != null && camera.level() == client.level && !camera.isRemoved() ? camera : client.player;
    }

    public static RingPacketView camera(Minecraft client) {
        Entity eye = eye(client);
        return new RingPacketView(eye.getX(), eye.getZ());
    }

    public static RingPacketView stream(Minecraft client) {
        RingClientChunkMapAccess storage = client.level == null ? null
                : RingClientChunkMaps.get(client.level.getChunkSource());
        return camera(client).atStorage(storage);
    }

    RingPacketView atStorage(RingClientChunkMapAccess storage) {
        if (storage == null) return this;
        int cx = storage.ringworld$centerChunkX();
        int cz = storage.ringworld$centerChunkZ();
        if (chunk(x) == cx && chunk(z) == cz) return this;
        return new RingPacketView(cx * 16.0 + 8.0, cz * 16.0 + 8.0);
    }

    /** Body corrections still apply, but only a moving, watched body can pre-empt a centre packet. */
    public static boolean movesBodyView(Minecraft client, int nextX, int nextZ) {
        return movesBodyView(eye(client) == client.player, client.player.chunkPosition().x(),
                client.player.chunkPosition().z(), nextX, nextZ);
    }

    static boolean movesBodyView(boolean watchingBody, int bodyX, int bodyZ, int nextX, int nextZ) {
        return watchingBody && (bodyX != nextX || bodyZ != nextZ);
    }

    public int chunkX(RingGeometry ring, int rawX) {
        return RingChunkCoordinates.nearestImageChunkX(rawX, chunk(x), ring);
    }

    public int chunkZ(RingGeometry ring, int rawZ) {
        return ring.nearestChunkZ(rawZ, chunk(z));
    }

    private static int chunk(double coordinate) {
        return (int) Math.floor(coordinate / 16.0);
    }

    public static BlockPos mapBlockPos(BlockPos pos) {
        RingGeometry ring = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (ring == null || client.player == null) return pos;
        return stream(client).block(ring, pos);
    }

    /** Keep every block in the same image as its owning chunk, including a half-period tie. */
    public BlockPos block(RingGeometry ring, BlockPos pos) {
        int x = (chunkX(ring, pos.getX() >> 4) << 4) | (pos.getX() & 15);
        int z = (chunkZ(ring, pos.getZ() >> 4) << 4) | (pos.getZ() & 15);
        return x == pos.getX() && z == pos.getZ() ? pos : new BlockPos(x, pos.getY(), z);
    }

    public static double mapZ(double z) {
        Minecraft client = Minecraft.getInstance();
        RingGeometry ring = ClientRingState.terrainGeometry();
        return client.player == null || ring == null || !ring.toroidal() ? z
                : ring.nearestImageZ(z, stream(client).z());
    }

    public static int mapChunkZ(int z) {
        Minecraft client = Minecraft.getInstance();
        RingGeometry ring = ClientRingState.terrainGeometry();
        return client.player == null || ring == null || !ring.toroidal() ? z : stream(client).chunkZ(ring, z);
    }

    public static double mapX(double x) {
        Minecraft client = Minecraft.getInstance();
        RingGeometry ring = ClientRingState.terrainGeometry();
        return ring == null || client.player == null ? x : ring.nearestImageX(x, stream(client).x());
    }

    public static int mapChunkX(int x) {
        Minecraft client = Minecraft.getInstance();
        RingGeometry ring = ClientRingState.terrainGeometry();
        return ring == null || client.player == null ? x : stream(client).chunkX(ring, x);
    }
}
