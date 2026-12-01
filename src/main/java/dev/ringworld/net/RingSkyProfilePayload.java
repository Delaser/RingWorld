package dev.ringworld.net;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingSkyProfile;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Live server-authoritative sky presentation update; terrain identity is unchanged. */
public record RingSkyProfilePayload(int backdrop, int lightSource, int formatVersion)
        implements RingPayload {
    public static final Type<RingSkyProfilePayload> ID = new Type<>(
            new ResourceLocation(RingWorldMod.MOD_ID, "sky_profile_v1"), RingSkyProfilePayload::decode);

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(backdrop);
        buffer.writeVarInt(lightSource);
        buffer.writeVarInt(formatVersion);
    }

    private static RingSkyProfilePayload decode(FriendlyByteBuf buffer) {
        return new RingSkyProfilePayload(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt());
    }

    public RingSkyProfilePayload {
        new RingSkyProfile(RingSkyProfile.Backdrop.fromId(backdrop),
                RingSkyProfile.LightSource.fromId(lightSource), formatVersion);
    }

    public static RingSkyProfilePayload from(RingSkyProfile profile) {
        if (profile == null) throw new IllegalArgumentException("sky profile is required");
        return new RingSkyProfilePayload(
                profile.backdrop().id(), profile.lightSource().id(), profile.formatVersion());
    }

    public RingSkyProfile profile() {
        return new RingSkyProfile(RingSkyProfile.Backdrop.fromId(backdrop),
                RingSkyProfile.LightSource.fromId(lightSource), formatVersion);
    }

    @Override
    public Type<? extends RingPayload> type() { return ID; }
}
