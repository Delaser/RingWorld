package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Only Ultra clients request a short-lived coverage subscription. */
public record RingUltraRequest(long worldHash, int session, int center) implements RingPayload {
    public static final Type<RingUltraRequest> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "ultra_request_v1"),
            buf -> new RingUltraRequest(buf.readLong(), buf.readVarInt(), buf.readVarInt()));

    @Override public void write(FriendlyByteBuf buf) {
        buf.writeLong(worldHash);
        buf.writeVarInt(session);
        buf.writeVarInt(center);
    }

    @Override public Type<? extends RingPayload> type() { return ID; }
}
