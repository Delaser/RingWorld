package dev.ringworld.client.compat;

import dev.ringworld.world.RingGeometry;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SodiumListCoverageTest {
    private final RingGeometry geometry = new RingGeometry(128, 2048);
    private final Vec3 eye = new Vec3(0, 64, 0);

    @Test
    void requiresAnObservedListAndExcludesBuiltAndFiniteExteriorSections() {
        var list = new SodiumListCoverage();
        assertFalse(list.ready(geometry, eye, 64, key -> fail()));
        list.visit(true, 0, 4, 0, true);
        list.visit(true, 0, 4, geometry.maxChunkZ() + 1, false);
        assertTrue(list.ready(geometry, eye, 128, key -> fail()));
    }

    @Test
    void rejectedSectionsCannotEstablishVisibility() {
        var list = new SodiumListCoverage();
        list.visit(false, 0, 4, 0, true);
        list.visit(false, 1, 4, 0, false);
        assertFalse(list.ready(geometry, eye, 64, key -> fail()));
    }

    @Test
    void onlyAcceptedUnbuiltSectionsCanBlockAVisibleList() {
        var list = new SodiumListCoverage();
        list.visit(true, 0, 4, 0, true);
        list.visit(false, 1, 4, 0, false);
        assertTrue(list.ready(geometry, eye, 64, key -> fail()));

        list.visit(true, 1, 4, 0, false);
        assertFalse(list.ready(geometry, eye, 64, key -> false));
        assertTrue(list.ready(geometry, eye, 64, key -> key == SectionPos.asLong(1, 4, 0)));
    }

    @Test
    void testsAirAndMissingMeshesOnTheNearestSideOfTheSeam() {
        var list = new SodiumListCoverage();
        int lastX = geometry.circumferenceChunks() - 1;
        list.visit(true, lastX, -2, 0, false);
        assertFalse(list.ready(geometry, eye, 64, key -> false));
        assertTrue(list.ready(geometry, eye, 64, key -> key == SectionPos.asLong(lastX, -2, 0)));
    }

    @Test
    void rechecksTheCurrentEyeWhenTheRendererReusesItsTerrainList() {
        var list = new SodiumListCoverage();
        list.visit(true, 5, 0, 0, false);
        assertTrue(list.ready(geometry, eye, 64, key -> fail()));
        assertFalse(list.ready(geometry, new Vec3(64, 64, 0), 64, key -> false));
    }
}
