package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingTrackCompatibilitySchema;

/** Exact-ABI state owned by one directed Create track edge identity. */
public interface RingCreate610TrackEdgeAccess {
    Object ringworld$trackGenerationToken();

    RingTrackCompatibilitySchema ringworld$trackSchemaOrNull();

    int ringworld$xWindingLaps();

    boolean ringworld$trackReady();

    void ringworld$initializeTrackEdge(
            RingTrackCompatibilitySchema schema, int winding, boolean ready);

    void ringworld$reconcileTrackReady(RingTrackCompatibilitySchema schema);

    void ringworld$markTrackPending();
}
