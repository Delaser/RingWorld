package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketAccess.DirectedEdgeWire;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class RingCreate610TrackPacketCodecTest {
    @Test
    void moreThanOneThousandDirectedEdgesRoundTripWithoutAnArtificialCap() {
        List<DirectedEdgeWire> source = new ArrayList<>();
        for (int index = 0; index < 2_048; index++)
            source.add(new DirectedEdgeWire(index, index + 1, (index & 1) == 0 ? 1 : -1));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        RingCreate610TrackPacketCodec.write(buffer, source);
        assertEquals(source, RingCreate610TrackPacketCodec.read(buffer, source.size()));
        assertEquals(0, buffer.readableBytes());
    }

    @Test
    void countMismatchAndTruncatedPayloadFailBeforeAllocationOrRead() {
        FriendlyByteBuf mismatch = new FriendlyByteBuf(Unpooled.buffer());
        mismatch.writeVarInt(2_048);
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackPacketCodec.read(mismatch, 2_047));

        FriendlyByteBuf truncated = new FriendlyByteBuf(Unpooled.buffer());
        truncated.writeVarInt(2_048);
        assertThrows(IllegalStateException.class,
                () -> RingCreate610TrackPacketCodec.read(truncated, 2_048));
    }
}
