package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingAtlasResume;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Selection comes before terrain. Empty groups carry the final ordered commit. */
public record RingAtlasResumeResult(long worldHash, long revision, long contentFingerprint, byte[] groups)
        implements CustomPacketPayload {
    public static final Type<RingAtlasResumeResult> ID = new Type<>(Identifier.fromNamespaceAndPath(
            RingWorldMod.MOD_ID, "terrain_atlas_resume_result_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RingAtlasResumeResult> CODEC = StreamCodec.composite(
            ByteBufCodecs.LONG, RingAtlasResumeResult::worldHash,
            ByteBufCodecs.VAR_LONG, RingAtlasResumeResult::revision,
            ByteBufCodecs.LONG, RingAtlasResumeResult::contentFingerprint,
            ByteBufCodecs.byteArray(RingAtlasResume.MAX_GROUPS), RingAtlasResumeResult::groups,
            RingAtlasResumeResult::new);

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
