package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Session topology follows the authoritative layout, including for a Nether login. */
public record RingNetherTopologyPayload(long fingerprint, boolean enabled)
        implements CustomPacketPayload {
    public static final Type<RingNetherTopologyPayload> ID = new Type<>(
            Identifier.fromNamespaceAndPath(RingWorldMod.MOD_ID, "nether_topology_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingNetherTopologyPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.LONG, RingNetherTopologyPayload::fingerprint,
                    ByteBufCodecs.BOOL, RingNetherTopologyPayload::enabled,
                    RingNetherTopologyPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
