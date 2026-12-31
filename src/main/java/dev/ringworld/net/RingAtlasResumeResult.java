package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingAtlasResume;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Server selection or final verification for an interrupted Atlas transfer. */
public record RingAtlasResumeResult(long worldHash, long revision, long contentFingerprint, byte[] groups) implements RingPayload {
    public static final Type<RingAtlasResumeResult> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_resume_result_v1"),
            buf -> new RingAtlasResumeResult(buf.readLong(), buf.readVarLong(), buf.readLong(),
                    buf.readByteArray(RingAtlasResume.MAX_GROUPS)));

    @Override public void write(FriendlyByteBuf buf) {
        buf.writeLong(worldHash);
        buf.writeVarLong(revision);
        buf.writeLong(contentFingerprint);
        buf.writeByteArray(groups);
    }

    @Override public Type<? extends RingPayload> type() { return ID; }
}
