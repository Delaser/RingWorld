package dev.ringworld.client.menu;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class OrbitalMenuTest {
    @Test
    void usersCanIndependentlyPersistTheOriginalMenuAndMute(@TempDir Path directory) throws IOException {
        assertEquals(new MenuPreferences(true, false), MenuPreferences.read(directory));
        Path legacy = directory.resolve("orbital-menu-muted.txt");
        Files.writeString(legacy, "true\n");
        assertEquals(new MenuPreferences(true, true), MenuPreferences.read(directory));
        for (boolean orbital : new boolean[]{false, true}) {
            for (boolean muted : new boolean[]{true, false}) {
                var settings = new MenuPreferences(orbital, muted);
                settings.write(directory);
                assertEquals(settings, MenuPreferences.read(directory));
            }
        }
        assertEquals("true\n", Files.readString(legacy));
    }

    @Test
    void automationAndTheExplicitEscapeHatchLeaveTheOriginalTitleUntouched() {
        assertTrue(MenuPreferences.bypass(new Properties(), true));
        Properties flags = new Properties();
        flags.setProperty("ringworld.disableSeedPreview", "true");
        flags.setProperty("othermod.uiTest", "true");
        flags.setProperty("ringworld.captureMapCompass", "false");
        assertFalse(MenuPreferences.bypass(flags, false));
        for (String flag : new String[]{"vanillaMenu", "creationUiTest", "multiplayerTestRole",
                "curvedObjectCapture", "captureAtlasWalls", "layoutSwitchFirst", "productionLifecycleTest",
                "fidelityGallery", "floatingStructureReview", "distortionTrial"}) {
            Properties test = new Properties();
            test.setProperty("ringworld." + flag, "true");
            assertTrue(MenuPreferences.bypass(test, false), flag);
        }
    }

    @Test
    void wideHoldRotatesTerrainAndKeepsTheEyeFixed() {
        Camera start = Camera.auto(Camera.TOP);
        Camera end = Camera.auto(Camera.RETURN);
        assertEquals(1, start.zoom());
        assertEquals(1, end.zoom());
        assertEquals(start.yaw(), end.yaw());
        assertEquals(-Camera.WIDE / Camera.ROTATION, end.turn() - start.turn(), 1e-12);
        assertEquals(0, Camera.auto(Camera.LAND).zoom());
        assertEquals(Camera.auto(0).zoom(), Camera.auto(Camera.PERIOD).zoom());
        assertEquals(Camera.auto(0).turn(), Camera.auto(Camera.ROTATION).turn());
        assertTrue(Camera.auto(Camera.RETURN + 1).inward());
    }

    @Test
    void wideAndTallViewportsKeepTheImageIsotropicAndCenterAboveTheControls() {
        for (int[] size : new int[][]{{320, 240}, {534, 300}, {3440, 1440}, {720, 1280}}) {
            int width = size[0], height = size[1];
            var view = Globe.Viewport.fit(width, height);
            assertEquals(view.sx() * width / Globe.W, view.sy() * height / Globe.H, 1e-12);
            assertEquals((height - 26) * 0.5, view.centerY() * height / Globe.H, 1e-12);
        }
    }

    @Test
    void detailTransitionsReachTheSameEndpointsOnTheReturnTrip() {
        for (double[] range : new double[][]{{1270, 1700}, {1740, 2360}}) {
            double low = range[0], high = range[1];
            assertEquals(0, Globe.transition(low - 1, low, high));
            assertEquals(0.5, Globe.transition((low + high) / 2, low, high));
            assertEquals(1, Globe.transition(high + 1, low, high));
        }
    }
}
