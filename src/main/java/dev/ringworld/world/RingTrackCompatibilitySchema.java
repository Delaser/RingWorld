package dev.ringworld.world;

import java.util.Objects;

/** Immutable identity shared by a RingWorld/Create track graph save and packet. */
public record RingTrackCompatibilitySchema(
        int schemaVersion,
        int circumferenceBlocks,
        String createVersion) {
    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String CREATE_6_0_10 = "6.0.10";

    public RingTrackCompatibilitySchema {
        if (schemaVersion != CURRENT_SCHEMA_VERSION)
            throw new IllegalArgumentException("unsupported track schema: " + schemaVersion);
        if (circumferenceBlocks <= 0 || circumferenceBlocks > Integer.MAX_VALUE / 2)
            throw new IllegalArgumentException("invalid track circumference: " + circumferenceBlocks);
        Objects.requireNonNull(createVersion, "createVersion");
        if (!CREATE_6_0_10.equals(createVersion))
            throw new IllegalArgumentException("unsupported Create graph ABI: " + createVersion);
    }

    public int circumferenceHalfBlocks() {
        return Math.multiplyExact(circumferenceBlocks, 2);
    }

    public void requireCompatible(RingTrackCompatibilitySchema peer) {
        if (!equals(peer)) throw new IllegalArgumentException(
                "RingWorld/Create track schema mismatch: local=" + this + ", peer=" + peer);
    }
}
