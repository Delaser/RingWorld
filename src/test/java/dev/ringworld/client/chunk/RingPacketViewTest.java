package dev.ringworld.client.chunk;

import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingPacketViewTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);
    private record Storage(int ringworld$centerChunkX, int ringworld$centerChunkZ) implements RingClientChunkMapAccess {
        public void ringworld$clearAllChunks() { fail("Selecting an owner must never evict chunks"); }
        public boolean ringworld$accepts(int x, int z) {
            return Math.abs(x - ringworld$centerChunkX) <= 9 && Math.abs(z - ringworld$centerChunkZ) <= 9;
        }
    }

    @Test
    void bodyAndRemoteRemainSeparateAcrossTheProjectionCut() {
        var body = new RingPacketView(0, 1);
        var storage = new Storage(0, 1);
        for (int center : new int[]{63, 64, 65}) {
            var camera = new RingPacketView(center, 2);
            for (int x = 62; x <= 66; x++) {
                var view = body.owner(RING, x, 2, storage, camera);
                assertSame(camera, view);
                assertEquals(x, view.chunkX(RING, x));
                BlockPos raw = new BlockPos(x * 16 + 15, 177, 33);
                assertEquals(raw, view.block(RING, raw));
            }
            assertSame(body, body.owner(RING, 127, 2, storage, camera));
            assertSame(body, body.owner(RING, 63, 2, null, camera));
            assertEquals(-1, body.chunkX(RING, 127));
        }
    }

    @Test
    void rawPairChoosesOneOwnerOnEitherToroidalAxis() {
        var ring = RING.netherTorus();
        var body = new RingPacketView(0, 0);
        var storage = new Storage(0, 0);
        var camera = new RingPacketView(128, 33);
        var view = body.owner(ring, 1, 33, storage, camera);
        assertSame(camera, view);
        assertEquals(129, view.chunkX(ring, 1));
        assertEquals(33, view.chunkZ(ring, 33));
        assertSame(body, body.owner(ring, 1, 63, storage, camera));
    }
}
