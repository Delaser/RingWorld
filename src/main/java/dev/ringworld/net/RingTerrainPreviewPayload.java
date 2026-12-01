package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingTerrainPreviewStage;
import java.io.IOException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** One coarse seed-derived map used only while real Atlas cells are incomplete. */
public record RingTerrainPreviewPayload(long worldHash, int stage, byte[] data)
        implements RingPayload {
    public static final Type<RingTerrainPreviewPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_preview_v2"), RingTerrainPreviewPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(worldHash);
        buffer.writeVarInt(stage);
        buffer.writeByteArray(data);
    }

    private static RingTerrainPreviewPayload decode(FriendlyByteBuf buffer) {
        return new RingTerrainPreviewPayload(
                buffer.readLong(),
                buffer.readVarInt(),
                buffer.readByteArray(RingTerrainPreview.MAX_COMPRESSED_BYTES));
    }

    public RingTerrainPreviewPayload {
        RingTerrainPreviewStage.fromWireValue(stage);
        if (data == null) throw new IllegalArgumentException("terrain-preview data is required");
        if (data.length == 0 || data.length > RingTerrainPreview.MAX_COMPRESSED_BYTES) {
            throw new IllegalArgumentException("invalid terrain-preview payload size");
        }
        try {
            RingTerrainPreview preview = RingTerrainPreview.decode(data);
            if (preview.worldHash() != worldHash) {
                throw new IllegalArgumentException("terrain-preview world hash mismatch");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("invalid terrain-preview body", exception);
        }
        data = data.clone();
    }

    @Override
    public byte[] data() { return data.clone(); }

    @Override
    public Type<? extends RingPayload> type() { return ID; }
}
