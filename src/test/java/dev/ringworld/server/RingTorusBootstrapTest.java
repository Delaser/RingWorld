package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RingTorusBootstrapTest {
    @TempDir Path world;

    @Test void savedGraphReadsPrecedeLevelAttachmentAndRemainThreadLocal() throws IOException {
        var marker = world.resolve("ringworld-torus-v1");
        Files.writeString(marker, "torus-v1");
        var source = new RingGeometry(416, 2048);
        var before = RingNether.forGraph();
        var result = RingNether.withSavedGraphTopology(marker, source, () -> {
            assertEquals(source.netherTorus(), RingNether.forGraph());
            assertTrue(RingNether.periodicId("minecraft:the_nether"));
            assertFalse(RingNether.periodicId("minecraft:the_end"));
            assertSame(before, java.util.concurrent.CompletableFuture.supplyAsync(RingNether::forGraph).join());
            assertThrows(IllegalArgumentException.class, () -> RingNether.withSavedGraphTopology(
                    world.resolve("unmarked"), source, () -> {
                        assertNull(RingNether.forGraph());
                        assertFalse(RingNether.periodicId("minecraft:the_nether"));
                        assertTrue(RingNether.periodicId("minecraft:overworld"));
                        throw new IllegalArgumentException("probe");
                    }));
            return RingNether.forGraph();
        });
        assertEquals(3328, result.widthBlocks());
        assertSame(before, RingNether.forGraph());
    }

    @Test void anUnmarkedGraphCannotBorrowTheClientOrOverrideItAfterAFailure() throws IOException {
        var marker = world.resolve("ringworld-torus-v1");
        var source = new RingGeometry(128, 2048);
        var old = RingNether.forGraph();
        var stale = new RingGeometry(416, 4096).netherTorus();
        RingNether.setClientGeometry(stale);
        try {
            assertThrows(IllegalStateException.class, () -> RingNether.withSavedGraphTopology(
                    marker, source, () -> {
                        assertNull(RingNether.forGraph());
                        throw new IllegalStateException("reader stopped");
                    }));
            assertSame(stale, RingNether.forGraph());
            Files.writeString(marker, "damaged");
            assertThrows(IllegalStateException.class, () -> RingNether.withSavedGraphTopology(
                    marker, source, () -> fail("must validate the marker first")));
            assertSame(stale, RingNether.forGraph());
        } finally {
            RingNether.setClientGeometry(old);
        }
    }

    @Test void enabledCreatesOnlyTheExpectedMarker() throws IOException {
        Path marker = world.resolve("ringworld-torus-v1");
        Path nether = world.resolve("DIM-1");
        Files.createDirectories(nether.resolve("region"));
        assertFalse(RingNether.marked(marker));
        RingNether.initialize(marker, nether, true);
        assertEquals("torus-v1", Files.readString(marker));
        assertTrue(RingNether.marked(marker));
    }

    @Test void missingMarkerIsVanillaEvenWithSavedChunks() throws IOException {
        Path marker = world.resolve("ringworld-torus-v1");
        Path nether = world.resolve("DIM-1");
        RingNether.initialize(marker, nether, false);
        assertFalse(Files.exists(marker));
        Files.createDirectories(nether.resolve("region"));
        Files.writeString(nether.resolve("region/r.-1.-1.mca"), "old world");
        assertFalse(RingNether.marked(marker));
        assertFalse(Files.exists(marker));
    }

    @Test void orphanedMarkerCannotAcquireANewLayout() throws IOException {
        Path marker = world.resolve("ringworld-torus-v1");
        Files.writeString(marker, "torus-v1\r\n");
        assertTrue(RingNether.marked(marker));
        for (boolean requested : new boolean[]{true, false}) {
            assertThrows(IllegalStateException.class,
                    () -> RingNether.initialize(marker, world.resolve("DIM-1"), requested));
        }
        assertEquals("torus-v1\r\n", Files.readString(marker));
    }

    @Test void invalidMarkerNeverSelectsEitherTopology() throws IOException {
        Path marker = world.resolve("ringworld-torus-v1");
        for (String invalid : new String[]{"", "torus-v2", "torus-v1\nmore", " ".repeat(128) + "torus-v1"}) {
            Files.writeString(marker, invalid);
            assertThrows(IllegalStateException.class, () -> RingNether.marked(marker));
            assertEquals(invalid, Files.readString(marker));
        }
        assertThrows(IllegalStateException.class, () -> RingNether.marked(world));
    }

    @Test void savedRegionsInAnyStorePreserveExistingTopology() throws IOException {
        for (String store : new String[]{"region", "entities", "poi"}) {
            for (String name : new String[]{"r.-1.0.mca", "c.4.5.mcc", "third-party.db"}) {
                Path nether = world.resolve(store + name);
                Path marker = world.resolve("ringworld-torus-v1");
                Path file = Files.createDirectories(nether.resolve(store)).resolve(name);
                Files.writeString(file, "retained");
                RingNether.initialize(marker, nether, true);
                assertFalse(Files.exists(marker));
                assertEquals("retained", Files.readString(file));
            }
        }
    }
}
