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

/** New saves only. Never reinterpret an existing Nether's chunks. */
public final class RingNether {
    private RingNether() {}
    private record Session(MinecraftServer server, RingGeometry geometry) {}
    private static volatile Session active;

    // Graph nodes carry a dimension key but no Level. Keep the two lifetimes separate.
    private static volatile RingGeometry clientGeometry;

    public static void setClientGeometry(RingGeometry geometry) {
        clientGeometry = geometry;
    }

    public static RingGeometry forGraph() {
        Session s = active;
        return s == null ? clientGeometry : s.geometry;
    }

    public static boolean periodic(net.minecraft.resources.ResourceKey<Level> key) {
        return key == Level.OVERWORLD || (key == Level.NETHER && forGraph() != null);
    }

    public static boolean periodicId(String id) {
        return "minecraft:overworld".equals(id) || ("minecraft:the_nether".equals(id) && forGraph() != null);
    }

    public static boolean supported() {
        // The build capability is the 26.4 default. A launch override affects
        // new worlds only. An existing world's marker always owns its topology.
        String override = System.getProperty("ringworld.netherTorus");
        return override == null ? RingNether.class.getResource("/ringworld-nether-prototype.txt") != null
                : Boolean.parseBoolean(override);
    }

    static Path marker(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("ringworld-torus-v1");
    }

    public static void onNewWorld(ServerLevel world) {
        if (world.dimension() != Level.OVERWORLD || !supported()) return;
        try {
            Path nether = ((RingWorldStorageAccess) world.getServer()).ringworld$getDimensionPath(Level.NETHER);
            markIfEmpty(nether, marker(world.getServer()));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot record Nether topology", e);
        }
    }

    static void markIfEmpty(Path nether, Path marker) throws IOException {
        // An older world's terrain, entities and points of interest share
        // coordinates. Never reinterpret any of them with a second period.
        if (Files.exists(marker)) return;
        for (String store : new String[]{"region", "entities", "poi"}) {
            Path chunks = nether.resolve(store);
            if (Files.notExists(chunks)) continue;
            try (var files = Files.list(chunks)) {
                if (files.anyMatch(file -> file.getFileName().toString().endsWith(".mca"))) return;
            }
        }
        Files.writeString(marker, "torus-v1", java.nio.file.StandardOpenOption.CREATE_NEW);
    }

    public static RingGeometry attach(ServerLevel world) {
        var server = world.getServer();
        if (world.dimension() != Level.NETHER
                || !Files.isRegularFile(marker(server))) return null;
        var source = RingWorldServer.geometryFor(server.overworld());
        var ring = source.netherTorus();
        if (!(world.getChunkSource().getGenerator() instanceof RingNetherGenerator generator))
            throw new IllegalStateException("This experimental Nether requires the torus generator");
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
