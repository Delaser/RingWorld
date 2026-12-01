package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Requests an immediate authoritative status and starts observing progress. */
public record RingAtlasPregenerationStatusRequestPayload(long worldHash) implements RingPayload {
    public static final Type<RingAtlasPregenerationStatusRequestPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "atlas_pregen_status_request_v1"), RingAtlasPregenerationStatusRequestPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(worldHash);
    }

    private static RingAtlasPregenerationStatusRequestPayload decode(FriendlyByteBuf buffer) {
        return new RingAtlasPregenerationStatusRequestPayload(
                buffer.readLong());
    }
    @Override public Type<? extends RingPayload> type() { return ID; }
}
