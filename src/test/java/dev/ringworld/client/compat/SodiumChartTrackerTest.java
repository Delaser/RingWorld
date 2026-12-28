package dev.ringworld.client.compat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SodiumChartTrackerTest {
    @Test void missingAccessorOnlyAllowsVanillaWhenNoRendererIsPresent() {
        assertFalse(SodiumChartTracker.hasRenderer(new ClassLoader(null) { }));
        for (String marker : new String[] {"net.caffeinemc.mods.sodium", "me.jellysquid.mods.sodium",
                "org.embeddedt.embeddium"}) {
            assertTrue(SodiumChartTracker.hasRenderer(new ClassLoader(null) {
                @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
                    if (name.startsWith(marker + ".")) throw new NoClassDefFoundError(name);
                    throw new ClassNotFoundException(name);
                }
            }));
        }
    }
}
