package dev.ringworld.api;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingCompatibilityContractTest {
    @Test
    void contractIsVersionedAndMatchesOnlyExplicitLoadedIds() {
        assertEquals(1, RingCompatibilityContract.VERSION);
        assertEquals(1, RingWorldApi.API_VERSION);

        var conflicts = RingCompatibilityContract.findLoadedConflicts(
                List.of("minecraft", "fabric-api", "CANVAS", "example-safe-mod"));
        assertEquals(1, conflicts.size());
        assertEquals("canvas", conflicts.getFirst().modId());
        assertEquals(RingCompatibilityContract.Area.RENDERER, conflicts.getFirst().area());
    }

    @Test
    void supportedTerrainRenderersAreNotDeclaredConflictsOnEitherLoader() {
        for (var ids : List.of(
                List.of("minecraft", "fabricloader", "fabric-api", "ringworld", "sodium", "distanthorizons"),
                List.of("minecraft", "neoforge", "ringworld", "sodium", "distanthorizons"))) {
            assertTrue(RingCompatibilityContract.findLoadedConflicts(ids).isEmpty(), ids.toString());
        }
    }

    @Test
    void chunkSchedulersAreNotRejectedByName() {
        assertTrue(RingCompatibilityContract.findLoadedConflicts(List.of("ringworld", "c2me")).isEmpty());
    }

    @Test
    void publishedInventoryCannotBeMutatedByCallers() {
        assertThrows(UnsupportedOperationException.class,
                () -> RingCompatibilityContract.knownConflicts().clear());
    }

    @Test
    void fabricMetadataAdvertisesTheSameCompatibilityApiVersion() throws Exception {
        try (var stream = RingCompatibilityContractTest.class.getClassLoader()
                .getResourceAsStream("fabric.mod.json")) {
            if (stream == null) throw new IllegalStateException("fabric.mod.json is missing");
            var root = JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(RingCompatibilityContract.VERSION,
                    root.getAsJsonObject("custom")
                            .get("ringworld:compatibility_api").getAsInt());
        }
    }
}
