package dev.ringworld.server;

import dev.ringworld.world.RingChunkFilter;
import dev.ringworld.world.RingGeometry;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RingUltraServerTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);
    private static final ChunkPos EYE = new ChunkPos(126, 0);
    private static final RingChunkFilter REMOTE = RingChunkFilter.forView(EYE, 8, RING);

    @Test void seamCrossingKeepsTheSameBoundedWindow() {
        assertTrue(RingUltraServer.tracksCamera(RING, 0, REMOTE, 2028.5, EYE));
        assertTrue(RingUltraServer.tracksCamera(RING, 0, REMOTE, -19.5, new ChunkPos(-2, 0)));
        assertTrue(RingUltraServer.tracksCamera(RING, 0, REMOTE, 53.5, new ChunkPos(3, 0)));
        assertTrue(RingUltraServer.tracksCamera(RING, 256, REMOTE, 0.0, new ChunkPos(0, 0)));
        assertFalse(RingUltraServer.tracksCamera(RING, 256, REMOTE, -0.5, new ChunkPos(-1, 0)));
        assertFalse(RingUltraServer.tracksCamera(RING, 256, REMOTE, 2028.5, EYE));
        assertFalse(RingUltraServer.tracksCamera(RING, 1024, REMOTE, 2028.5, EYE));
    }

    @Test void returningToTheBodyRevokesTheRemoteWindow() {
        var body = RingChunkFilter.forView(new ChunkPos(64, 1), 8, RING);
        assertFalse(RingUltraServer.tracksCamera(RING, 0, body, 2028.5, EYE));
        assertFalse(RingUltraServer.tracksCamera(RING, 0, REMOTE, 2028.5, new ChunkPos(126, 23)));
        assertFalse(RingUltraServer.tracksCamera(RING, 0, ChunkTrackingView.of(EYE, 8), 2028.5, EYE));
        assertFalse(RingUltraServer.tracksCamera(RING, 0, ChunkTrackingView.EMPTY, 2028.5, EYE));
        var torus = RingChunkFilter.forView(EYE, 8, RING.netherTorus());
        assertFalse(RingUltraServer.tracksCamera(RING, 0, torus, 2028.5, EYE));
    }
}
