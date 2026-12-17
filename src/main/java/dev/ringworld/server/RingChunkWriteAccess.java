package dev.ringworld.server;

import org.jetbrains.annotations.Nullable;

/** Per-storage backpressure for the Overworld chunk map. */
public interface RingChunkWriteAccess {
    @Nullable RingChunkWriteTracker ringworld$chunkWrites();
}
