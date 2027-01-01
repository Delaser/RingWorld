package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingAtlasResume;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Optional offer of fully populated Atlas groups retained after disconnect. */
public record RingAtlasResumePayload(long worldHash, int sampleStep, int columns, int rows, byte[] offer) implements RingPayload {
    public static final Type<RingAtlasResumePayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_resume_v1"),
            buf -> new RingAtlasResumePayload(buf.readLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readByteArray(RingAtlasResume.MAX_OFFER)));

    @Override public void write(FriendlyByteBuf buf) {
        buf.writeLong(worldHash);
        buf.writeVarInt(sampleStep);
        buf.writeVarInt(columns);
        buf.writeVarInt(rows);
        buf.writeByteArray(offer);
    }

    @Override public Type<? extends RingPayload> type() { return ID; }
}
