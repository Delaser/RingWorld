package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingAtlasBatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Optional cold-join acceleration. Revisions and ordinary tile packets stay unchanged. */
public record RingAtlasBatchPayload(long worldHash, int stream, int sequence, byte[] data) implements CustomPacketPayload {
    public static final Type<RingAtlasBatchPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(
            RingWorldMod.MOD_ID, "terrain_atlas_batch_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingAtlasBatchPayload> CODEC = StreamCodec.composite(
            RingWireCodecs.LONG, RingAtlasBatchPayload::worldHash,
            ByteBufCodecs.VAR_INT, RingAtlasBatchPayload::stream,
            ByteBufCodecs.VAR_INT, RingAtlasBatchPayload::sequence,
            ByteBufCodecs.byteArray(RingAtlasBatch.MAX_BYTES), RingAtlasBatchPayload::data,
            RingAtlasBatchPayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
