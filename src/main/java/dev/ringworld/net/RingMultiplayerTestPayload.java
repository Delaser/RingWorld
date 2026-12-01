package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Opt-in development result packet used by the two-client seam regression. */
public record RingMultiplayerTestPayload(String role, String phase, boolean passed, double value)
        implements RingPayload {
    public static final Type<RingMultiplayerTestPayload> ID =
            new Type<>(new ResourceLocation(RingWorldMod.MOD_ID, "multiplayer_test"), RingMultiplayerTestPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeUtf(role);
        buffer.writeUtf(phase);
        buffer.writeBoolean(passed);
        buffer.writeDouble(value);
    }

    private static RingMultiplayerTestPayload decode(FriendlyByteBuf buffer) {
        return new RingMultiplayerTestPayload(
                buffer.readUtf(),
                buffer.readUtf(),
                buffer.readBoolean(),
                buffer.readDouble());
    }

    @Override
    public Type<? extends RingPayload> type() {
        return ID;
    }
}
