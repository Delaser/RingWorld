package dev.ringworld.world;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingSurfaceWeatherTest {
    @Test
    void clearWeatherIsAnExactNoOp() {
        assertEquals(1.0F, RingSurfaceWeather.reveal(0.0F));
    }

    @Test
    void fullRainIsVisibleButClearlyFaded() {
        float reveal = RingSurfaceWeather.reveal(1.0F);
        assertEquals(0.65F, reveal, 0.000001F);
        assertTrue(reveal > 0.0F && reveal < 1.0F);
    }

    @Test
    void changingRainKeepsAContinuousBoundedFade() {
        assertEquals(0.825F, RingSurfaceWeather.reveal(0.5F), 0.000001F);
        float previous = 1.0F;
        for (int step = 0; step <= 1000; step++) {
            float current = RingSurfaceWeather.reveal(step / 1000.0F);
            assertTrue(Float.isFinite(current) && current >= 0.65F && current <= previous);
            assertTrue(previous - current < 0.0005F, "weather transition must not jump");
            previous = current;
        }
    }

    @Test
    void outOfRangeOrMalformedWeatherCannotHideTheSurface() {
        assertEquals(1.0F, RingSurfaceWeather.reveal(-10.0F));
        assertEquals(0.65F, RingSurfaceWeather.reveal(10.0F), 0.000001F);
        for (float value : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertEquals(0.65F, RingSurfaceWeather.reveal(value), 0.000001F);
        }
    }

    @Test
    void liveAndAtlasRainUseTheSameDistanceRampAndIndependentGenerationFog() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("src/client/resources/assets"))) {
            root = root.getParent();
        }
        if (root == null) throw new AssertionError("Missing client shader sources");
        Path assets = root.resolve("src/client/resources/assets");
        String live = Files.readString(assets.resolve("minecraft/shaders/include/ringworld_handoff.glsl"));
        String atlas = Files.readString(assets.resolve("ringworld/shaders/core/ring_surface.fsh"));
        assertTrue(live.contains("mix(nearReveal, farReveal, detail)"));
        assertTrue(atlas.contains("1.0 - 0.35 * rain * terrainDetail"));
        for (String layer : new String[]{"solid", "cutout", "cutout_mipped", "translucent", "tripwire"}) {
            Path file = assets.resolve("minecraft/shaders/core/rendertype_" + layer + ".json");
            var uniforms = JsonParser.parseString(Files.readString(file)).getAsJsonObject()
                    .getAsJsonArray("uniforms");
            for (String name : new String[]{"RingWorldLegacyProxyRevealScale", "RingWorldLegacyGenerationFog"}) {
                int count = 0;
                for (var entry : uniforms) {
                    var value = entry.getAsJsonObject();
                    if (!name.equals(value.get("name").getAsString())) continue;
                    assertEquals("float", value.get("type").getAsString());
                    assertEquals(1, value.get("count").getAsInt());
                    count++;
                }
                assertEquals(1, count, layer + " must bind " + name + " exactly once");
            }
        }
        for (float rain : new float[]{0F, 0.5F, 1F}) {
            for (float fog : new float[]{0F, 0.2F, 0.88F}) {
                float near = 1F - fog;
                float far = near * RingSurfaceWeather.reveal(rain);
                for (int step = 0; step <= 100; step++) {
                    float detail = step / 100F;
                    assertEquals(near * (1F - 0.35F * rain * detail),
                            near + (far - near) * detail, 0.000001F);
                }
            }
        }
    }
}
