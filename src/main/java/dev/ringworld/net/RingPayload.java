package dev.ringworld.net;

import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Each play channel carries exactly one payload, with no loader-specific envelope. */
public interface RingPayload {
    Type<?> type();

    void write(FriendlyByteBuf buffer);

    record Type<T extends RingPayload>(ResourceLocation id, Function<FriendlyByteBuf, T> reader) {
        public T decode(FriendlyByteBuf buffer) {
            T payload = reader.apply(buffer);
            if (buffer.isReadable()) {
                throw new IllegalArgumentException("Trailing bytes on " + id);
            }
            return payload;
        }
    }
}
