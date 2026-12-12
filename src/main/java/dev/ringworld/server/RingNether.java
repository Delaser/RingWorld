package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingNetherGenerator;
import dev.ringworld.world.RingWorldStorageAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/** New integrated saves only. Never reinterpret an existing Nether's chunks. */
public final class RingNether {
    private RingNether() {}
    private record Session(MinecraftServer server, RingGeometry geometry) {}
    private static volatile Session active;

    static Path marker(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("ringworld-torus-v1");
    }

    public static void onNewWorld(ServerLevel world) {
        if (world.dimension() != Level.OVERWORLD || !world.getServer().isSingleplayer()
                || RingNether.class.getResource("/ringworld-nether-prototype.txt") == null) return;
        try {
            Path chunks = ((RingWorldStorageAccess)world.getServer()).ringworld$getDimensionPath(Level.NETHER)
                    .resolve("region");
            if (Files.isDirectory(chunks)) {
                try (var files = Files.list(chunks)) {
                    if (files.anyMatch(file -> file.getFileName().toString().endsWith(".mca"))) return;
                }
            }
            Files.writeString(marker(world.getServer()), "torus-v1");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot record Nether topology", e);
        }
    }

    public static RingGeometry attach(ServerLevel world) {
        var server = world.getServer();
        if (world.dimension() != Level.NETHER || !server.isSingleplayer()
                || !Files.isRegularFile(marker(server))) return null;
        var source = RingWorldServer.geometryFor(server.overworld());
        var ring = new RingGeometry(Math.multiplyExact(source.widthBlocks(), 8), source.circumferenceBlocks(), true);
        if (!(world.getChunkSource().getGenerator() instanceof RingNetherGenerator generator))
            throw new IllegalStateException("This experimental Nether requires the 26.4 torus generator");
        generator.ringworld$wrapNether(world.getChunkSource().randomState(), ring, world.getSeed());
        active = new Session(server, ring);
        RingWorldMod.LOGGER.info("[torus] attached {} x {} Nether without Atlas", ring.circumferenceBlocks(), ring.widthBlocks());
        return ring;
    }

    public static RingGeometry geometry(MinecraftServer server) {
        Session s = active;
        return s != null && s.server == server ? s.geometry : null;
    }

    public static void unload(ServerLevel world) {
        if (world.dimension() == Level.NETHER && geometry(world.getServer()) != null) active = null;
    }
}
