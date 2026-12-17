package dev.ringworld.server;

import dev.ringworld.world.AtlasPregenerationState;

import java.time.Duration;

import static dev.ringworld.world.AtlasPregenerationState.*;

/** Server-thread accounting for one uninterrupted generation run, excluding checkpoint time. */
final class RingAtlasGenerationRate {
    private int startingPresentCells;
    private long elapsedNanos;
    private long startedNanos;

    void transition(AtlasPregenerationState from, AtlasPregenerationState to, int present, long now) {
        if (from == to) return;
        if (from == RUNNING) elapsedNanos += Math.max(0L, now - startedNanos);
        if (to == RUNNING) {
            // Players can load thousands of cells while generation is idle or paused.
            // Retrying after a checkpoint keeps the same run and its accumulated time.
            if (from == IDLE || from == PAUSED) {
                startingPresentCells = present;
                elapsedNanos = 0L;
            }
            startedNanos = now;
        }
    }

    int baseline(int present) {
        // Shutdown can invalidate dirty samples in chunks that already unloaded.
        return Math.min(startingPresentCells, present);
    }

    Duration elapsed(AtlasPregenerationState state, long now) {
        return Duration.ofNanos(elapsedNanos + (state == RUNNING ? Math.max(0L, now - startedNanos) : 0L));
    }
}
