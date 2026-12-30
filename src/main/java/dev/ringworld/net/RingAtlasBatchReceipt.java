package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Receipt for a batch applied on the client owner thread. Never grants data access. */
public record RingAtlasBatchReceipt(long worldHash, int stream, int sequence, boolean accepted)
        implements CustomPacketPayload {
    public static final Type<RingAtlasBatchReceipt> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(
            RingWorldMod.MOD_ID, "terrain_atlas_batch_receipt_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingAtlasBatchReceipt> CODEC = StreamCodec.composite(
            RingWireCodecs.LONG, RingAtlasBatchReceipt::worldHash,
            ByteBufCodecs.VAR_INT, RingAtlasBatchReceipt::stream,
            ByteBufCodecs.VAR_INT, RingAtlasBatchReceipt::sequence,
            ByteBufCodecs.BOOL, RingAtlasBatchReceipt::accepted,
            RingAtlasBatchReceipt::new);

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
