package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingNetherGenerator;
import dev.ringworld.world.RingWorldStorageAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.storage.LevelResource;

/** New saves only. Never reinterpret an existing Nether's chunks. */
public final class RingNether {
    private RingNether() {}
    private record Session(MinecraftServer server, RingGeometry geometry, RingFortress fortress) {}
    private static volatile Session active;

    static Path marker(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("ringworld-torus-v1");
    }

    public static void onNewWorld(ServerLevel world, boolean enabled) {
        if (world.dimension() != Level.OVERWORLD) return;
        var server = world.getServer();
        var nether = ((RingWorldStorageAccess)server).ringworld$getDimensionPath(Level.NETHER);
        try {
            initialize(marker(server), nether, enabled, world.structureManager().shouldGenerateStructures());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot record Nether topology", e);
        }
    }

    static void initialize(Path marker, Path nether, boolean enabled) throws IOException {
        initialize(marker, nether, enabled, false);
    }

    static Path fortressMarker(Path marker) {
        return marker.resolveSibling("ringworld-fortress-v1");
    }

    static void initialize(Path marker, Path nether, boolean enabled, boolean structures) throws IOException {
        // Called only while establishing the Overworld layout. A leftover marker
        // without those settings cannot tell us the old dimensions.
        if (!Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(fortressMarker(marker), LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Nether topology marker without saved RingWorld settings: " + marker);
        }
        if (!enabled) return;
        for (String store : new String[] {"region", "entities", "poi"}) {
            Path path = nether.resolve(store);
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) continue;
            try (var files = Files.list(path)) {
                if (files.findAny().isPresent()) return;
            }
        }
        Files.writeString(marker, "torus-v1", StandardOpenOption.CREATE_NEW);
        if (structures) Files.writeString(fortressMarker(marker), "fortress-v1", StandardOpenOption.CREATE_NEW);
    }

    static boolean marked(Path marker) {
        return marked(marker, "torus-v1");
    }

    static boolean marked(Path marker, String token) {
        if (Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) return false;
        try {
            if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(marker) > 64 || !Files.readString(marker).strip().equals(token)) {
                throw new IllegalStateException("Invalid Nether topology marker: " + marker);
            }
            return true;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read Nether topology: " + marker, e);
        }
    }

    public static RingGeometry attach(ServerLevel world) {
        var server = world.getServer();
        if (world.dimension() != Level.NETHER || !marked(marker(server))) return null;
        var source = RingWorldServer.geometryFor(server.overworld());
        var ring = source.netherTorus();
        if (!(world.getChunkSource().getGenerator() instanceof RingNetherGenerator generator))
            throw new IllegalStateException("This save requires a compatible Nether torus generator");
        generator.ringworld$wrapNether(world.getChunkSource().randomState(), ring, world.getSeed());
        var fortress = marked(fortressMarker(marker(server)), "fortress-v1")
                && world.structureManager().shouldGenerateStructures() ? RingFortress.plan(world, ring) : null;
        active = new Session(server, ring, fortress);
        dev.ringworld.world.RingTrackSpace.nether(ring);
        RingWorldMod.LOGGER.info("[torus] attached {} x {} Nether without Atlas", ring.circumferenceBlocks(), ring.widthBlocks());
        return ring;
    }

    public static RingGeometry geometry(MinecraftServer server) {
        Session s = active;
        return s != null && s.server == server ? s.geometry : null;
    }

    public static void installFortress(ChunkGeneratorStructureState state, StructureManager manager, ChunkAccess chunk) {
        Session session = active;
        if (session != null && session.fortress != null) session.fortress.install(state, manager, chunk);
    }

    public static void unload(ServerLevel world) {
        if (world.dimension() == Level.NETHER && geometry(world.getServer()) != null) {
            active = null;
            dev.ringworld.world.RingTrackSpace.nether(null);
        }
    }
}
