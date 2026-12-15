package dev.ringworld.client.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.BitSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingSurfaceStructuresTest {
    @Test void mixedPageSkipsGroundAndFindsSeparateDecksWithoutMovingUploadPosition() {
        var bytes = ByteBuffer.allocate(42 * 24).order(ByteOrder.nativeOrder()).position(6 * 24);
        for (int face = 0; face < 6; face++)
            bytes.putFloat(bytes.position() + face * 6 * 24 + 12, face == 3 || face == 4 ? 8f : 12f);
        BitSet result = RingSurfaceStructures.scan(bytes, 6, 36);
        assertEquals(BitSet.valueOf(new long[]{0b100110}), result);
        assertEquals(6 * 24, bytes.position());
        assertNull(RingSurfaceStructures.scan(bytes, 18, 30));
        assertThrows(IllegalArgumentException.class, () -> RingSurfaceStructures.scan(bytes, 1, 36));
    }
}
