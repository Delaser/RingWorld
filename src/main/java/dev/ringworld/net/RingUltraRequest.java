package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only Ultra clients request a short-lived coverage subscription. */
public record RingUltraRequest(long worldHash, int session, int center) implements CustomPacketPayload {
    public static final Type<RingUltraRequest> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(
            RingWorldMod.MOD_ID, "ultra_request_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingUltraRequest> CODEC = StreamCodec.composite(
            RingWireCodecs.LONG, RingUltraRequest::worldHash,
            ByteBufCodecs.VAR_INT, RingUltraRequest::session,
            ByteBufCodecs.VAR_INT, RingUltraRequest::center, RingUltraRequest::new);

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
