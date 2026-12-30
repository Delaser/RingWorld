package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Receipt for a batch applied on the client owner thread. Never grants data access. */
public record RingAtlasBatchReceipt(long worldHash, int stream, int sequence, boolean accepted)
        implements RingPayload {
    public static final Type<RingAtlasBatchReceipt> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "terrain_atlas_batch_receipt_v1"),
            buf -> new RingAtlasBatchReceipt(buf.readLong(), buf.readVarInt(), buf.readVarInt(),
                    buf.readBoolean()));

    @Override public void write(FriendlyByteBuf buf) {
        buf.writeLong(worldHash);
        buf.writeVarInt(stream);
        buf.writeVarInt(sequence);
        buf.writeBoolean(accepted);
    }

    @Override public Type<? extends RingPayload> type() { return ID; }
}
