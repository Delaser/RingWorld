package dev.ringworld.world;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingTorusStructureTest {
    @Test void allCornerAndAxisImagesRetainTheSamePieceAndOwner() {
        for (var ring : new RingGeometry[]{new RingGeometry(1024, 2048, true),
                new RingGeometry(2048, 16384, true), new RingGeometry(4096, 32768, true)}) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int x = dx < 0 ? 2 : dx > 0 ? ring.circumferenceBlocks() - 3 : 200;
                int z = dz < 0 ? 2 : dz > 0 ? ring.widthBlocks() - 3 : 200;
                var piece = new BoundingBox(x - 24, 38, z - 24, x + 24, 64, z + 24);
                for (int i = -24; i <= 24; i++) for (int j = -24; j <= 24; j++) {
                    int cx = ring.wrapBlockX(x + i), cz = ring.wrapBlockZ(z + j);
                    var p = RingStructureWindow.near(piece, cx, 55, cz, ring);
                    assertEquals(x + i, p.getX());
                    assertEquals(z + j, p.getZ());
                    assertTrue(piece.isInside(p));
                    var owner = new ChunkPos(cx >> 4, cz >> 4);
                    var window = new BoundingBox(owner.getMinBlockX(), 0, owner.getMinBlockZ(),
                            owner.getMaxBlockX(), 255, owner.getMaxBlockZ());
                    assertTrue(RingStructureWindow.window(piece, window, ring).isInside(p));
                    assertEquals(new ChunkPos(p), RingStructureWindow.chunk(piece, owner, ring));
                }
                assertEquals(x - 24, piece.minX());
                assertEquals(z - 24, piece.minZ());
            }
        }
    }
}
