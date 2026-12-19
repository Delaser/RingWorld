package dev.ringworld.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RingTorusBootstrapTest {
    @TempDir Path world;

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
