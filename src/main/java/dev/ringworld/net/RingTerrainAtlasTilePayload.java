package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** One independently cacheable colour-and-height tile. */
public record RingTerrainAtlasTilePayload(long worldHash, int tileX, int tileZ, byte[] data)
        implements RingPayload {
    public static final Type<RingTerrainAtlasTilePayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_tile_v4"), RingTerrainAtlasTilePayload::decode);

    public RingTerrainAtlasTilePayload {
        if (data == null || data.length > 4096) throw new IllegalArgumentException("Invalid Atlas tile size");
        data = data.clone();
    }

    @Override
    public byte[] data() { return data.clone(); }

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(worldHash);
        buffer.writeVarInt(tileX);
        buffer.writeVarInt(tileZ);
        buffer.writeByteArray(data);
    }

    private static RingTerrainAtlasTilePayload decode(FriendlyByteBuf buffer) {
        return new RingTerrainAtlasTilePayload(
                buffer.readLong(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readByteArray(4096));
    }

    @Override
    public Type<? extends RingPayload> type() { return ID; }
}
