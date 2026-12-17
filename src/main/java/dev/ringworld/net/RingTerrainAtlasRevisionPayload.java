package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Commits an atlas revision after every preceding changed tile has been sent. */
public record RingTerrainAtlasRevisionPayload(long worldHash, long revision)
        implements RingPayload {
    public static final Type<RingTerrainAtlasRevisionPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_revision_v1"), RingTerrainAtlasRevisionPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(worldHash);
        buffer.writeVarLong(revision);
    }

    private static RingTerrainAtlasRevisionPayload decode(FriendlyByteBuf buffer) {
        return new RingTerrainAtlasRevisionPayload(
                buffer.readLong(),
                buffer.readVarLong());
    }

    @Override
    public Type<? extends RingPayload> type() { return ID; }
}
