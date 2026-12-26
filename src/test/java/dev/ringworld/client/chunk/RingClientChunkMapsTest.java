package dev.ringworld.client.chunk;

import java.lang.invoke.MethodHandles;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingClientChunkMapsTest {
    private static final class Storage {
        static MethodHandles.Lookup lookup() {
            return MethodHandles.lookup();
        }
    }

    private static final class Cache {
        private volatile Storage active = new Storage();
        private Storage auxiliary;
        private static volatile Storage camera;
    }

    private static final class Ambiguous {
        private volatile Storage first;
        private volatile Storage second;
    }

    @Test
    void followsTheInstalledMapAcrossSecondaryCamerasAndRadiusChanges() throws Throwable {
        var reader = RingClientChunkMaps.resolve(Cache.class, Storage.lookup());
        var first = new Cache();
        var second = new Cache();
        first.auxiliary = new Storage();
        Cache.camera = new Storage();
        assertSame(first.active, reader.invoke(first));
        first.active = new Storage();
        Cache.camera = new Storage();
        assertSame(first.active, reader.invoke(first));
        assertSame(second.active, reader.invoke(second));
    }

    @Test
    void refusesToMoveAnAmbiguousOrUnknownStorageLayout() {
        assertThrows(NoSuchFieldException.class, () -> RingClientChunkMaps.resolve(Ambiguous.class, Storage.lookup()));
        assertThrows(NoSuchFieldException.class, () -> RingClientChunkMaps.resolve(Storage.class, Storage.lookup()));
    }
}
