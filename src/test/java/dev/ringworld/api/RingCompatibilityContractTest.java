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
        assertEquals("canvas", conflicts.get(0).modId());
        assertEquals(RingCompatibilityContract.Area.RENDERER, conflicts.get(0).area());
    }

    @Test
    void optionalTerrainAdaptersAreNotUnconditionalConflicts() {
        for (var ids : List.of(
                List.of("minecraft", "fabricloader", "fabric-api", "ringworld", "sodium", "iris", "distanthorizons"),
                List.of("minecraft", "forge", "ringworld", "embeddium", "oculus", "distanthorizons"),
                List.of("minecraft", "neoforge", "ringworld", "embeddium", "oculus", "distanthorizons"))) {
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
    void activeMetadataAdvertisesTheSameCompatibilityApiVersion() throws Exception {
        var loader = getClass().getClassLoader();
        if (loader.getResource("dev/ringworld/platform/forge/ForgePlayChannels.class") != null) {
            var files = loader.getResources("META-INF/mods.toml");
            while (files.hasMoreElements()) {
                try (var stream = files.nextElement().openStream()) {
                    String metadata = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    if (metadata.lines().noneMatch(line -> line.equals("modId=\"ringworld\""))) continue;
                    assertTrue(metadata.lines().anyMatch(line -> line.equals(
                            "\"ringworld:compatibility_api\"=" + RingCompatibilityContract.VERSION)));
                    return;
                }
            }
        } else {
            var files = loader.getResources("fabric.mod.json");
            while (files.hasMoreElements()) {
                try (var stream = files.nextElement().openStream()) {
                    var root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (!root.get("id").getAsString().equals("ringworld")) continue;
                    assertEquals(RingCompatibilityContract.VERSION, root.getAsJsonObject("custom")
                            .get("ringworld:compatibility_api").getAsInt());
                    return;
                }
            }
        }
        throw new AssertionError("RingWorld loader metadata is missing");
    }
}
