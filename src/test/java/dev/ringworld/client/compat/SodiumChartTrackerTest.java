package dev.ringworld.client.compat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SodiumChartTrackerTest {
    private final Sections renderSectionManager = new Sections();

    static final class Sections implements SodiumChartTracker.LimitedBuild {
        boolean limited;
        @Override public void ringworld$preparing(boolean value) { limited = value; }
        int frame;
        boolean dirty;
        public void update(Object camera, Object viewport, int frame, boolean spectator) {
            assertEquals("camera", camera);
            assertEquals("view", viewport);
            assertTrue(spectator);
            assertTrue(limited);
            this.frame = frame;
            dirty = false;
        }
        public void markGraphDirty() { dirty = true; }
    }

    @Test void provisionalVisibilityLeavesTheRealFrameForTheUploadedMeshes() throws Throwable {
        SodiumChartTracker.prepareLists(java.lang.invoke.MethodHandles.lookup(), this, Sections.class,
                Object.class, Object.class, "camera", "view", 47, true);
        assertEquals(47, renderSectionManager.frame);
        assertNotEquals(47, SodiumChartTracker.visibilityFrame(47, true));
        assertEquals(47, SodiumChartTracker.visibilityFrame(47, false));
        assertNotEquals(0, renderSectionManager.frame);
        assertTrue(renderSectionManager.dirty);
        assertFalse(renderSectionManager.limited);
    }

    @Test void onlyThePreliminaryPassUsesAtMostEightChunks() {
        assertEquals(128f, SodiumChartTracker.searchDistance(384f, true));
        assertEquals(32f, SodiumChartTracker.searchDistance(32f, true));
        assertEquals(384f, SodiumChartTracker.searchDistance(384f, false));
    }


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
