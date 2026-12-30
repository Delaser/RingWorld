package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingUltraCoverage;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Independent, bounded batches. Do not mix with authority or revision of the base Atlas. */
public record RingUltraPayload(long worldHash, int session, byte[] bytes) implements CustomPacketPayload {
    public static final int BATCH = 64;
    private static final int RECORD = 4 + 4 * RingUltraCoverage.CELLS;
    private static final int MAX = RECORD * BATCH;
    public static final Type<RingUltraPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(
            RingWorldMod.MOD_ID, "ultra_cover_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingUltraPayload> CODEC = StreamCodec.composite(
            RingWireCodecs.LONG, RingUltraPayload::worldHash, ByteBufCodecs.VAR_INT, RingUltraPayload::session,
            ByteBufCodecs.byteArray(MAX + 128), RingUltraPayload::bytes, RingUltraPayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }

    public static final class Writer {
        private final ByteBuffer buf = ByteBuffer.allocate(MAX);
        public boolean full() { return !buf.hasRemaining(); }
        public boolean empty() { return buf.position() == 0; }

        public void add(int x, int z, int[] cover) {
            if (cover.length != RingUltraCoverage.CELLS) throw new IllegalArgumentException("coverage length");
            buf.putShort((short)x).putShort((short)z);
            buf.asIntBuffer().put(cover);
            buf.position(buf.position() + RECORD - 4);
        }

        public RingUltraPayload encode(long hash, int session) {
            var encoder = new Deflater(Deflater.BEST_SPEED);
            try {
                encoder.setInput(buf.array(), 0, buf.position());
                encoder.finish();
                byte[] compressed = new byte[buf.position() + 128];
                int n = encoder.deflate(compressed);
                if (!encoder.finished()) throw new IllegalStateException("Ultra compression overflow");
                return new RingUltraPayload(hash, session, Arrays.copyOf(compressed, n));
            } finally { encoder.end(); }
        }
    }

    @FunctionalInterface
    public interface Consumer { void apply(int x, int z, int[] samples); }

    public boolean decode(Consumer receiver) {
        var inflater = new Inflater();
        try {
            inflater.setInput(bytes);
            byte[] raw = new byte[MAX + 1];
            int n = inflater.inflate(raw);
            if (!inflater.finished() || inflater.getRemaining() != 0 || n == 0 || n % RECORD != 0) return false;
            var in = ByteBuffer.wrap(raw, 0, n);
            while (in.hasRemaining()) {
                int x = in.getShort(), z = in.getShort();
                int[] cells = new int[RingUltraCoverage.CELLS];
                in.asIntBuffer().get(cells);
                in.position(in.position() + RECORD - 4);
                receiver.apply(x, z, cells);
            }
            return true;
        } catch (DataFormatException ex) { return false; }
        finally { inflater.end(); }
    }
}
