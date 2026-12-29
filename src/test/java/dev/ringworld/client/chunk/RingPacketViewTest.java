package dev.ringworld.client.chunk;

import dev.ringworld.world.RingChartShift;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingPacketViewTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    private record Storage(int ringworld$centerChunkX, int ringworld$centerChunkZ) implements RingClientChunkMapAccess {
        @Override public void ringworld$clearAllChunks() { fail("Projection must never clear storage"); }
    }

    @Test
    void neighbouringPacketsFollowTheAnnouncedViewBeforeTheCameraEntityArrives() {
        var body = new RingPacketView(3.5, 16.5);
        assertEquals(-63, body.chunkX(RING, 65));
        var view = body.atStorage(new Storage(64, 2));
        for (int x = 56; x <= 72; x++) {
            assertEquals(x, view.chunkX(RING, x));
            var pos = new BlockPos(x * 16 + 8, 177, 34);
            assertEquals(pos, view.block(RING, pos));
        }
        assertSame(RingChartShift.NONE, RingChartShift.forSpawn(RING, 1048.5, 33.5, view.x(), view.z()));
        assertEquals(1032.5, RING.nearestImageX(1032.5, view.x()));
        assertSame(body, body.atStorage(null));
    }

    @Test
    void crossingEachAntipodeAndReturningUsesOnlySingleChunkSteps() {
        RingGeometry torus = RING.netherTorus();
        for (int direction : new int[]{1, -1}) {
            var eye = new RingPacketView(direction * 1016.5, direction * 504.5);
            for (int offset : new int[]{-1, 0, 1, 0, -1}) {
                int x = direction * (64 + offset);
                int z = direction * (32 + offset);
                int cx = eye.chunkX(torus, Math.floorMod(x, 128));
                int cz = eye.chunkZ(torus, Math.floorMod(z, 64));
                assertEquals(x, cx);
                assertEquals(z, cz);
                var view = eye.atStorage(new Storage(cx, cz));
                for (int i = -8; i <= 8; i++) {
                    var pos = new BlockPos((x + i) * 16 + 15, 70, (z - i) * 16);
                    var raw = new BlockPos(torus.wrapBlockX(pos.getX()), 70, torus.wrapBlockZ(pos.getZ()));
                    assertEquals(pos, view.block(torus, raw));
                }
                eye = new RingPacketView(cx * 16 + 8, cz * 16 + 8);
            }
        }
    }

    @Test
    void correctionsDoNotOverrideRemoteOrPendingViewsButBodyTeleportsStillRekey() {
        assertFalse(RingPacketView.movesBodyView(false, 0, 1, 0, 1));
        assertFalse(RingPacketView.movesBodyView(false, 0, 1, 60, 2));
        assertFalse(RingPacketView.movesBodyView(true, 0, 1, 0, 1));
        assertTrue(RingPacketView.movesBodyView(true, 0, 1, 60, 1));
        assertTrue(RingPacketView.movesBodyView(true, 0, 1, 0, 32));
    }

    @Test
    void seamAndOrdinaryWidthKeepTheirOriginalMeaning() {
        var eye = new RingPacketView(-0.25, 16.5);
        assertEquals(-1, eye.chunkX(RING, 127));
        assertEquals(0, eye.chunkX(RING, 0));
        assertEquals(75, eye.chunkZ(RING, 75));
        assertEquals(new BlockPos(-1, 70, 1207), eye.block(RING, new BlockPos(2047, 70, 1207)));
    }
}
