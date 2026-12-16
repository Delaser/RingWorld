package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Sent after the layout only to a peer that supports the same centre-flight rules. */
public record RingAxisFlightPayload(long fingerprint)
        implements CustomPacketPayload {
    public static final Type<RingAxisFlightPayload> ID = new Type<>(
            Identifier.fromNamespaceAndPath(RingWorldMod.MOD_ID, "axis_flight_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingAxisFlightPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.LONG, RingAxisFlightPayload::fingerprint,
                    RingAxisFlightPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
