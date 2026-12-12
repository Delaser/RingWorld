package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingTrackCompatibilitySchema;

/** Exact-ABI state owned by one Create track graph identity. */
public interface RingCreate610TrackGraphAccess {
    Object ringworld$trackGenerationToken();

    int ringworld$nativeNetId();

    RingTrackCompatibilitySchema ringworld$trackSchemaOrNull();

    boolean ringworld$trackReady();

    void ringworld$initializeTrackSchema(RingTrackCompatibilitySchema schema, boolean ready);

    void ringworld$reconcileTrackReady(RingTrackCompatibilitySchema schema);

    void ringworld$markTrackPending();
}
