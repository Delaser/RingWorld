package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Describes the tiled, world-specific distant terrain cache. */
public record RingTerrainAtlasMetadataPayload(long worldHash, int sampleStep, int columns, int rows,
                                              int tileSize, int presentCells, boolean complete,
                                              long revision, long contentFingerprint)
        implements RingPayload {
    public static final Type<RingTerrainAtlasMetadataPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_metadata_v5"), RingTerrainAtlasMetadataPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(this.worldHash());
        buffer.writeVarInt(this.sampleStep());
        buffer.writeVarInt(this.columns());
        buffer.writeVarInt(this.rows());
        buffer.writeVarInt(this.tileSize());
        buffer.writeVarInt(this.presentCells());
        buffer.writeBoolean(this.complete());
        buffer.writeVarLong(this.revision());
        buffer.writeLong(this.contentFingerprint());
    }

    private static RingTerrainAtlasMetadataPayload decode(FriendlyByteBuf buffer) {
        return new RingTerrainAtlasMetadataPayload(buffer.readLong(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readBoolean(), buffer.readVarLong(), buffer.readLong());
    }

    @Override
    public Type<? extends RingPayload> type() { return ID; }
}
