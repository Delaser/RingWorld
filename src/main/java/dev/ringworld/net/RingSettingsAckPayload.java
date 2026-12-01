package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Client acknowledgement of the independently verified immutable layout. */
public record RingSettingsAckPayload(int formatVersion, long fingerprint)
        implements RingPayload {
    public static final Type<RingSettingsAckPayload> ID =
            new Type<>(new ResourceLocation(RingWorldMod.MOD_ID, "settings_ack_v3"), RingSettingsAckPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(formatVersion);
        buffer.writeLong(fingerprint);
    }

    private static RingSettingsAckPayload decode(FriendlyByteBuf buffer) {
        return new RingSettingsAckPayload(
                buffer.readVarInt(),
                buffer.readLong());
    }

    @Override
    public Type<? extends RingPayload> type() {
        return ID;
    }
}
