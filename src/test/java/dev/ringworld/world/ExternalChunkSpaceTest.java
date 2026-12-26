package dev.ringworld.world;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ExternalChunkSpaceTest {
    public static String getShipManagingPos(Level level, int x, int z) {
        return x == -1791873 && z == 768127 ? "owned" : null;
    }

    public static boolean isChunkInShipyard(Level level, int x, int z) {
        return x == -1791873 && (z == 768127 || z == 768128);
    }

    @Test void schedulingSurvivesClaimRemovalWithoutGrantingStorageAccess() {
        var yard = ExternalChunkSpace.bindYard(ExternalChunkSpaceTest.class);
        var owner = ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, String.class);
        assertTrue(yard.owns(null, -1791873, 768128));
        assertFalse(owner.owns(null, -1791873, 768128));
        assertFalse(yard.owns(null, 127, 768128));
    }

    public static final class ClientOnly {}

    public static final class MixedApi {
        public ClientOnly clientLevel() { return null; }
        public static String getShipManagingPos(Level level, int x, int z) { return "owned"; }
    }

    @Test void bindDespiteAnUnrelatedMissingClientType() throws java.io.IOException {
        String name = MixedApi.class.getName();
        String missing = ClientOnly.class.getName();
        try (var in = MixedApi.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            byte[] bytes = java.util.Objects.requireNonNull(in).readAllBytes();
            var api = new ClassLoader(MixedApi.class.getClassLoader()) {
                @Override protected Class<?> loadClass(String type, boolean resolve) throws ClassNotFoundException {
                    if (type.equals(missing)) throw new ClassNotFoundException(type);
                    return super.loadClass(type, resolve);
                }
                Class<?> define() { return defineClass(name, bytes, 0, bytes.length); }
            }.define();
            assertThrows(NoClassDefFoundError.class,
                    () -> api.getMethod("getShipManagingPos", Level.class, int.class, int.class));
            assertTrue(ExternalChunkSpace.bind(api, String.class).owns(null, -1791873, 768127));
        }
    }

    @Test void requirePositiveClaimForTheExactPairOfChunkCoordinates() {
        var provider = ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, String.class);
        assertTrue(provider.owns(null, -1791873, 768127));
        assertFalse(provider.owns(null, -1791872, 768127));
        assertFalse(provider.owns(null, -1791873, 768128));
        assertFalse(provider.owns(null, 127, 768127));
    }

    @Test void requireExactApiDescriptor() {
        assertThrows(IllegalStateException.class, () -> ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, Object.class));
    }

    @Test void checkOnlyOutsideTheWorldAndStillRequireAClaim() {
        var ring = new RingGeometry(128, 2048);
        var torus = ring.netherTorus();
        assertFalse(ExternalChunkSpace.outsidePlayableArea(ring, -1, 0));
        assertFalse(ExternalChunkSpace.outsidePlayableArea(torus, 127, 63));
        assertTrue(ExternalChunkSpace.outsidePlayableArea(torus, 0, 64));
        assertTrue(ExternalChunkSpace.outsidePlayableArea(torus, 128, 0));
        assertTrue(ExternalChunkSpace.outsidePlayableArea(torus, -1791873, 768127));
        assertFalse(ExternalChunkSpace.owns(null, torus, -1791873, 768127));
    }

    @Test void worldQueriesNeverInferAPhysicalTransformFromCoordinatesAlone() {
        var ring = new RingGeometry(128, 2048);
        var point = new net.minecraft.world.phys.Vec3(-28669952.5, 128, 12290046.5);
        var box = new net.minecraft.world.phys.AABB(point, point.add(.3, .3, .3));
        for (var geometry : new RingGeometry[]{ring, ring.netherTorus()}) {
            assertSame(point, ExternalChunkSpace.physicalPoint(null, geometry, point));
            assertSame(box, ExternalChunkSpace.physicalBounds(null, geometry, box));
        }
    }
}
