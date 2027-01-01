package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingAtlasResume;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Optional offer of fully populated Atlas groups retained after disconnect. */
public record RingAtlasResumePayload(long worldHash, int sampleStep, int columns, int rows, byte[] offer) implements CustomPacketPayload {
    public static final Type<RingAtlasResumePayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(
            RingWorldMod.MOD_ID, "terrain_atlas_resume_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingAtlasResumePayload> CODEC = StreamCodec.composite(
            RingWireCodecs.LONG, RingAtlasResumePayload::worldHash,
            ByteBufCodecs.VAR_INT, RingAtlasResumePayload::sampleStep,
            ByteBufCodecs.VAR_INT, RingAtlasResumePayload::columns,
            ByteBufCodecs.VAR_INT, RingAtlasResumePayload::rows,
            ByteBufCodecs.byteArray(RingAtlasResume.MAX_OFFER), RingAtlasResumePayload::offer,
            RingAtlasResumePayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
