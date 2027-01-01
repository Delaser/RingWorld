package dev.ringworld.client.compat;

import java.net.URL;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class IrisProgramLayoutTest {
    private static ClassLoader loader(boolean phaseAdapter, boolean targets) {
        return new ClassLoader(null) {
            public URL getResource(String name) {
                if ((phaseAdapter && name.endsWith("/IrisPhaseUniforms.class"))
                        || (targets && name.endsWith("/WorldRenderTargets.class"))) {
                    return IrisProgramLayoutTest.class.getResource("IrisProgramLayoutTest.class");
                }
                return null;
            }
        };
    }

    @Test
    void theDualAdapterKeepsTheLightingCallbackAndSelectsOneShaderFamily() {
        for (boolean current : new boolean[]{true, false}) {
            var loader = loader(true, current);
            assertTrue(IrisProgramLayout.accepts(loader, "compat.IrisAtlasLightingMixin"));
            assertEquals(current, IrisProgramLayout.accepts(loader, "compat.IrisPhaseProjection"));
            assertEquals(current, IrisProgramLayout.accepts(loader, "compat.IrisPhaseUniforms"));
            assertEquals(!current, IrisProgramLayout.accepts(loader, "compat.IrisPackTargetAccess"));
            assertEquals(!current, IrisProgramLayout.accepts(loader, "compat.IrisPackProjectionUniforms"));
            assertEquals(!current, IrisProgramLayout.accepts(loader, "compat.IrisPackTerrainProjection"));
        }
    }

    @Test
    void otherGameLinesKeepTheirSingleAdapter() {
        for (boolean current : new boolean[]{true, false}) {
            var loader = loader(false, current);
            assertTrue(IrisProgramLayout.accepts(loader, "compat.IrisPackTerrainProjection"));
            assertTrue(IrisProgramLayout.accepts(loader, "compat.IrisPackProjectionUniforms"));
            assertTrue(IrisProgramLayout.accepts(loader, "compat.IrisPackTargetAccess"));
        }
    }
}
