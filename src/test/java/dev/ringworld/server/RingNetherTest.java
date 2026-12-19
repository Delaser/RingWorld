package dev.ringworld.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RingNetherTest {
    @TempDir Path root;

    @Test void newWorldOptOutAndOldUnmarkedSavesRemainOrdinary() throws IOException {
        var marker = root.resolve("ringworld-torus-v1");
        var nether = root.resolve("the_nether");
        assertFalse(RingNether.marked(marker));
        RingNether.initialize(marker, nether, false);
        assertFalse(RingNether.marked(marker));
        assertFalse(Files.exists(marker));
    }

    @Test void emptyStoresPermitCreationAndSettingsLossCannotReassignAnExistingTorus() throws IOException {
        var marker = root.resolve("ringworld-torus-v1");
        var nether = root.resolve("the_nether");
        for (String store : new String[] {"region", "entities", "poi"}) {
            Files.createDirectories(nether.resolve(store));
        }
        RingNether.initialize(marker, nether, true);
        assertEquals("torus-v1", Files.readString(marker));
        assertTrue(RingNether.marked(marker));
        for (boolean choice : new boolean[] {false, true}) {
            assertThrows(IllegalStateException.class, () -> RingNether.initialize(marker, nether, choice));
            assertTrue(RingNether.marked(marker));
        }
    }

    @Test void anyExistingNetherStoragePreventsReinterpretation() throws IOException {
        var marker = root.resolve("ringworld-torus-v1");
        for (String store : new String[] {"region", "entities", "poi"}) {
            var nether = root.resolve("nether-" + store);
            var file = Files.createDirectories(nether.resolve(store)).resolve("r.0.0.mca");
            Files.writeString(file, "existing");
            RingNether.initialize(marker, nether, true);
            assertFalse(RingNether.marked(marker));
            assertEquals("existing", Files.readString(file));
        }
    }

    @Test void malformedOrUnknownMarkersFailClosed() throws IOException {
        var marker = root.resolve("ringworld-torus-v1");
        Files.writeString(marker, "torus-v1\n");
        assertTrue(RingNether.marked(marker));
        for (String text : new String[] {"", "torus-v2", "false", "x".repeat(1000)}) {
            Files.writeString(marker, text);
            assertThrows(IllegalStateException.class, () -> RingNether.marked(marker));
            assertEquals(text, Files.readString(marker));
        }
        assertThrows(IllegalStateException.class, () -> RingNether.marked(root));
    }

    @Test void onlyNewEnabledStructureWorldsGetAFortressPolicy() throws IOException {
        for (boolean torus : new boolean[] {false, true}) {
            for (boolean structures : new boolean[] {false, true}) {
                Path folder = Files.createDirectory(root.resolve(torus + "-" + structures));
                Path marker = folder.resolve("ringworld-torus-v1");
                RingNether.initialize(marker, folder.resolve("the_nether"), torus, structures);
                assertEquals(torus, RingNether.marked(marker));
                assertEquals(torus && structures, RingNether.marked(RingNether.fortressMarker(marker), "fortress-v1"));
            }
        }
    }

    @Test void noRetrofitOrSilentReinterpretation() throws IOException {
        var marker = root.resolve("ringworld-torus-v1");
        var nether = root.resolve("the_nether");
        var policy = RingNether.fortressMarker(marker);
        Files.writeString(Files.createDirectories(nether.resolve("region")).resolve("r.0.0.mca"), "old");
        RingNether.initialize(marker, nether, true, true);
        assertFalse(Files.exists(policy));
        Files.writeString(marker, "torus-v1");
        assertFalse(RingNether.marked(policy, "fortress-v1"));
        Files.writeString(policy, "future");
        assertThrows(IllegalStateException.class, () -> RingNether.marked(policy, "fortress-v1"));
        assertTrue(RingNether.marked(marker));
    }
}
