package dev.ringworld.compat.create608;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.compat.create608.RingCreate608TrackPacketAccess.DirectedEdgeWire;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class RingCreate608TrackPacketCodecTest {
    @Test
    void moreThanOneThousandDirectedEdgesRoundTripWithoutAnArtificialCap() {
        List<DirectedEdgeWire> source = new ArrayList<>();
        for (int index = 0; index < 2_048; index++)
            source.add(new DirectedEdgeWire(index, index + 1, (index & 1) == 0 ? 1 : -1));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        RingCreate608TrackPacketCodec.write(buffer, source);
        assertEquals(source, RingCreate608TrackPacketCodec.read(buffer, source.size()));
        assertEquals(0, buffer.readableBytes());
    }

    @Test
    void countMismatchAndTruncatedPayloadFailBeforeAllocationOrRead() {
        FriendlyByteBuf mismatch = new FriendlyByteBuf(Unpooled.buffer());
        mismatch.writeVarInt(2_048);
        assertThrows(IllegalStateException.class,
                () -> RingCreate608TrackPacketCodec.read(mismatch, 2_047));

        FriendlyByteBuf truncated = new FriendlyByteBuf(Unpooled.buffer());
        truncated.writeVarInt(2_048);
        assertThrows(IllegalStateException.class,
                () -> RingCreate608TrackPacketCodec.read(truncated, 2_048));
    }
}
