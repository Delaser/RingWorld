package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Server-authoritative mutable policy and permission snapshot for one layout. */
public record RingBuildingSettingsPayload(long fingerprint, boolean enabled, boolean canControl)
        implements RingPayload {
    public static final Type<RingBuildingSettingsPayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "building_settings_v1"), RingBuildingSettingsPayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeLong(fingerprint);
        buffer.writeBoolean(enabled);
        buffer.writeBoolean(canControl);
    }

    private static RingBuildingSettingsPayload decode(FriendlyByteBuf buffer) {
        return new RingBuildingSettingsPayload(
                buffer.readLong(),
                buffer.readBoolean(),
                buffer.readBoolean());
    }
    @Override public Type<? extends RingPayload> type() { return ID; }
}
