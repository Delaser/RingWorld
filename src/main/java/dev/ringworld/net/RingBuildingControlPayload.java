package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** UI request; the server independently validates authority and world identity. */
public record RingBuildingControlPayload(long fingerprint, boolean enabled)
        implements RingPayload {
    public static final Type<RingBuildingControlPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "building_control_v1"), RingBuildingControlPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(fingerprint);
        buffer.writeBoolean(enabled);
    }

    private static RingBuildingControlPayload decode(FriendlyByteBuf buffer) {
        return new RingBuildingControlPayload(
                buffer.readLong(),
                buffer.readBoolean());
    }
    @Override public Type<? extends RingPayload> type() { return ID; }
}
