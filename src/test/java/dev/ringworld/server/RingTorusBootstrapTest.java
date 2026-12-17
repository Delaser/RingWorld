package dev.ringworld.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RingTorusBootstrapTest {
    @TempDir Path world;

    @Test void packagedDefaultAndEmptyNetherCreateOneMarker() throws IOException {
        if (System.getProperty("ringworld.netherTorus") == null) assertTrue(RingNether.supported());
        Path marker = world.resolve("ringworld-torus-v1");
        Path nether = world.resolve("DIM-1");
        Files.createDirectories(nether.resolve("region"));
        RingNether.markIfEmpty(nether, marker);
        assertEquals("torus-v1", Files.readString(marker));
        Files.writeString(marker, "existing");
        RingNether.markIfEmpty(nether, marker);
        assertEquals("existing", Files.readString(marker));
    }

    @Test void savedRegionsInAnyStorePreserveExistingTopology() throws IOException {
        for (String store : new String[]{"region", "entities", "poi"}) {
            Path nether = world.resolve(store);
            Path marker = world.resolve("ringworld-torus-v1");
            Path file = Files.createDirectories(nether.resolve(store)).resolve("r.-1.0.mca");
            Files.writeString(file, "retained");
            RingNether.markIfEmpty(nether, marker);
            assertFalse(Files.exists(marker));
            assertEquals("retained", Files.readString(file));
        }
    }
}
