package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingAtlasBatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Optional cold-join acceleration. Revisions and ordinary tile packets stay unchanged. */
public record RingAtlasBatchPayload(long worldHash, int stream, int sequence, byte[] data) implements RingPayload {
    public static final Type<RingAtlasBatchPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_batch_v1"),
            buf -> new RingAtlasBatchPayload(buf.readLong(), buf.readVarInt(), buf.readVarInt(),
                    buf.readByteArray(RingAtlasBatch.MAX_BYTES)));

    @Override public void write(FriendlyByteBuf buf) {
        buf.writeLong(worldHash);
        buf.writeVarInt(stream);
        buf.writeVarInt(sequence);
        buf.writeByteArray(data);
    }

    @Override public Type<? extends RingPayload> type() { return ID; }
}
