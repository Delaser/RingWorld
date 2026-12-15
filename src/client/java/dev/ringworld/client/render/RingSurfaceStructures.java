package dev.ringworld.client.render;

import java.nio.ByteBuffer;
import java.util.BitSet;

/** A bit per six-vertex face in an immutable POSITION_TEX_COLOR page.
 * Pages are quad-aligned. The offset skips any ground/rim prefix. */
final class RingSurfaceStructures {
    private RingSurfaceStructures() { }

    static BitSet scan(ByteBuffer source, int first, int vertices) {
        if (first % 6 != 0 || vertices % 6 != 0 || first < 0 || vertices < first)
            throw new IllegalArgumentException("Unaligned Atlas face range");
        BitSet bits = null;
        for (int i = first; i < vertices; i += 6) {
            if (source.getFloat(source.position() + i * 24 + 12) > 11.5f) {
                if (bits == null) bits = new BitSet();
                bits.set(i / 6);
            }
        }
        return bits;
    }
}
