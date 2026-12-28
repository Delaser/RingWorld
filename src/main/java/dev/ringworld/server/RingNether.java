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
import java.util.function.Supplier;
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
    private record Session(MinecraftServer server, RingGeometry geometry, RingFortress.Reservation fortress) {}
    private static volatile Session active;

    // Graph nodes carry a dimension key but no Level. Keep the two lifetimes separate.
    private static volatile RingGeometry clientGeometry;

    // Overworld data can contain graphs for dimensions whose levels do not exist yet.
    // An unmarked save must also shadow any previous integrated-client geometry.
    private record SavedGraph(RingGeometry torus) {}
    private static final ThreadLocal<SavedGraph> READING_GRAPH = new ThreadLocal<>();

    public static <T> T withSavedGraphTopology(MinecraftServer server, Supplier<T> read) {
        return withSavedGraphTopology(marker(server), RingWorldServer.geometryFor(server.overworld()), read);
    }

    static <T> T withSavedGraphTopology(Path marker, RingGeometry source, Supplier<T> read) {
        SavedGraph previous = READING_GRAPH.get();
        SavedGraph current = new SavedGraph(marked(marker) ? source.netherTorus() : null);
        READING_GRAPH.set(current);
        try {
            return read.get();
        } finally {
            if (previous == null) READING_GRAPH.remove();
            else READING_GRAPH.set(previous);
        }
    }

    public static void setClientGeometry(RingGeometry geometry) {
        clientGeometry = geometry;
    }

    public static RingGeometry forGraph() {
        SavedGraph saved = READING_GRAPH.get();
        if (saved != null) return saved.torus();
        Session s = active;
        return s == null ? clientGeometry : s.geometry;
    }

    public static boolean periodic(net.minecraft.resources.ResourceKey<Level> key) {
        return key == Level.OVERWORLD || (key == Level.NETHER && forGraph() != null);
    }

    public static boolean periodicId(String id) {
        return "minecraft:overworld".equals(id) || ("minecraft:the_nether".equals(id) && forGraph() != null);
    }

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
        Path fortress = fortressMarker(marker);
        if (!Files.notExists(fortress, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Fortress marker without saved RingWorld settings: " + fortress);
        }
        // Called only while establishing the Overworld layout. A leftover marker
        // without those settings cannot tell us the old dimensions.
        if (!Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) {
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
        if (structures) Files.writeString(fortress, "fortress-v1", StandardOpenOption.CREATE_NEW);
    }

    static boolean marked(Path marker) {
        return marked(marker, "torus-v1");
    }

    static boolean fortressEnabled(Path marker) {
        return marked(fortressMarker(marker), "fortress-v1");
    }

    private static boolean marked(Path marker, String token) {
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
        if (world.dimension() != Level.NETHER) return null;
        boolean reserved = fortressEnabled(marker(server));
        if (!marked(marker(server))) {
            if (reserved) throw new IllegalStateException("Fortress marker without Nether torus");
            return null;
        }
        var source = RingWorldServer.geometryFor(server.overworld());
        var ring = source.netherTorus();
        if (!(world.getChunkSource().getGenerator() instanceof RingNetherGenerator generator))
            throw new IllegalStateException("This save requires a compatible Nether torus generator");
        generator.ringworld$wrapNether(world.getChunkSource().randomState(), ring, world.getSeed());
        var fortress = reserved && world.structureManager().shouldGenerateStructures()
                ? RingFortress.plan(world, ring) : null;
        active = new Session(server, ring, fortress);
        RingWorldMod.LOGGER.info("[torus] attached {} x {} Nether without Atlas", ring.circumferenceBlocks(), ring.widthBlocks());
        return ring;
    }

    public static void reserveFortress(ChunkGeneratorStructureState state, StructureManager manager,
                                       ChunkAccess chunk) {
        Session s = active;
        if (s != null && s.fortress != null) s.fortress.install(state, manager, chunk);
    }

    public static RingGeometry geometry(MinecraftServer server) {
        Session s = active;
        return s != null && s.server == server ? s.geometry : null;
    }

    public static void unload(ServerLevel world) {
        if (world.dimension() == Level.NETHER && geometry(world.getServer()) != null) active = null;
    }
}
