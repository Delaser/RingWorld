package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Lets a client reuse a complete atlas cached by world hash. */
public record RingTerrainAtlasRequestPayload(long worldHash, long revision, boolean cacheComplete, long contentFingerprint)
        implements RingPayload {
    public static final Type<RingTerrainAtlasRequestPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_request_v3"), RingTerrainAtlasRequestPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(worldHash);
        buffer.writeVarLong(revision);
        buffer.writeBoolean(cacheComplete);
        buffer.writeLong(contentFingerprint);
    }

    private static RingTerrainAtlasRequestPayload decode(FriendlyByteBuf buffer) {
        return new RingTerrainAtlasRequestPayload(
                buffer.readLong(),
                buffer.readVarLong(),
                buffer.readBoolean(),
                buffer.readLong());
    }

    @Override
    public Type<? extends RingPayload> type() { return ID; }
}
