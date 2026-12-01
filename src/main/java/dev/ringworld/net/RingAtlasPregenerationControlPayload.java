package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.AtlasPregenerationAction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** One explicit user action for the versioned atlas-pregeneration channel. */
public record RingAtlasPregenerationControlPayload(long worldHash, AtlasPregenerationAction action)
        implements RingPayload {
    public static final Type<RingAtlasPregenerationControlPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "atlas_pregen_control_v1"), RingAtlasPregenerationControlPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(worldHash);
        buffer.writeVarInt(action.wireValue());
    }

    private static RingAtlasPregenerationControlPayload decode(FriendlyByteBuf buffer) {
        return new RingAtlasPregenerationControlPayload(
                buffer.readLong(),
                AtlasPregenerationAction.fromWireValue(buffer.readVarInt()));
    }

    public RingAtlasPregenerationControlPayload {
        if (action == null) throw new IllegalArgumentException("action is required");
    }

    @Override public Type<? extends RingPayload> type() { return ID; }
}
