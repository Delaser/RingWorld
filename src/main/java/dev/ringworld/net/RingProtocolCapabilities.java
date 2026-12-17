package dev.ringworld.net;

import java.util.List;
import java.util.function.Predicate;

/** Loader-neutral required-channel contract used before the settings handshake begins. */
public final class RingProtocolCapabilities {
    private static final List<RingPayload.Type<? extends RingPayload>>
            REQUIRED_CLIENTBOUND = List.of(
                    RingSettingsPayload.ID, RingSkyProfilePayload.ID, RingBuildingSettingsPayload.ID, RingTerrainPreviewPayload.ID);

    private RingProtocolCapabilities() { }

    public static List<RingPayload.Type<? extends RingPayload>>
            requiredClientbound() {
        return REQUIRED_CLIENTBOUND;
    }

    public static boolean supportsRequiredClientbound(
            Predicate<RingPayload.Type<? extends RingPayload>> supported) {
        if (supported == null) throw new IllegalArgumentException("capability query is required");
        return REQUIRED_CLIENTBOUND.stream().allMatch(supported);
    }
}
