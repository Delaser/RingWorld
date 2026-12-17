package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketAccess.DirectedEdgeWire;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/** Exact-tuple atomic directed-winding extension for Create's native edge list. */
public final class RingCreate610TrackPacketCodec {
    private static final int MINIMUM_WIRE_BYTES = Integer.BYTES + 1 + 1;

    private RingCreate610TrackPacketCodec() { }

    public static List<DirectedEdgeWire> read(
            FriendlyByteBuf buffer, int nativeDirectedEdgeCount) {
        int extensionCount = buffer.readVarInt();
        requireReadableShape(nativeDirectedEdgeCount, extensionCount, buffer.readableBytes());
        List<DirectedEdgeWire> wires = new ArrayList<>(extensionCount);
        for (int index = 0; index < extensionCount; index++) {
            int winding = buffer.readInt();
            if (winding == Integer.MIN_VALUE)
                throw new IllegalStateException(
                        "RingWorld/Create graph packet winding is not reversible");
            wires.add(new DirectedEdgeWire(
                    buffer.readVarInt(), buffer.readVarInt(), winding));
        }
        return List.copyOf(wires);
    }

    public static void write(FriendlyByteBuf buffer, List<DirectedEdgeWire> wires) {
        buffer.writeVarInt(wires.size());
        for (DirectedEdgeWire wire : wires) {
            buffer.writeInt(wire.xWindingLaps());
            buffer.writeVarInt(wire.fromNetId());
            buffer.writeVarInt(wire.toNetId());
        }
    }

    static void requireReadableShape(
            int nativeDirectedEdgeCount, int extensionCount, int readableBytes) {
        if (nativeDirectedEdgeCount < 0 || extensionCount != nativeDirectedEdgeCount)
            throw new IllegalStateException(
                    "Create graph packet winding count/order mismatch: native="
                            + nativeDirectedEdgeCount + ", winding=" + extensionCount);
        long minimumBytes = (long) extensionCount * MINIMUM_WIRE_BYTES;
        if (readableBytes < 0 || minimumBytes > readableBytes)
            throw new IllegalStateException(
                    "RingWorld/Create graph packet winding payload is truncated: edges="
                            + extensionCount + ", readable=" + readableBytes);
    }
}
