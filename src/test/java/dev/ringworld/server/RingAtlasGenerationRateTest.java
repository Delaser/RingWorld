package dev.ringworld.server;

import dev.ringworld.world.AtlasPregenerationProgress;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static dev.ringworld.world.AtlasPregenerationState.*;
import static org.junit.jupiter.api.Assertions.*;

class RingAtlasGenerationRateTest {
    private static final long SECOND = 1_000_000_000L;
    private final RingAtlasGenerationRate rate = new RingAtlasGenerationRate();

    private AtlasPregenerationProgress running(int present, long seconds) {
        return AtlasPregenerationProgress.snapshot(RUNNING, 0, 1024, rate.baseline(present),
                present, 262_144, rate.elapsed(RUNNING, seconds * SECOND), Optional.empty());
    }

    @Test void activationExcludesCellsExploredWhileIdle() {
        rate.transition(IDLE, RUNNING, 30_720, 90 * SECOND);
        var first = running(30_720, 91);
        assertEquals(30_720, first.presentCells());
        assertEquals(0.0, first.cellsPerSecond());
        assertTrue(first.eta().isEmpty());
        assertEquals(1024.0, running(31_744, 91).cellsPerSecond());
        assertEquals(Duration.ofSeconds(225), running(31_744, 91).eta().orElseThrow());
        // Replay the 26.4 moving-client sample as a deterministic calculation.
        var elapsed = rate.elapsed(RUNNING, 90 * SECOND + 21_698_910_000L);
        var finished = AtlasPregenerationProgress.snapshot(RUNNING, 1024, 1024,
                rate.baseline(262_144), 262_144, 262_144, elapsed, Optional.empty());
        assertEquals(231_424L, Math.round(finished.cellsPerSecond() * elapsed.toNanos() / SECOND));
        assertEquals(Duration.ZERO, finished.eta().orElseThrow());
    }

    @Test void resumeStartsBothCountersTogether() {
        rate.transition(IDLE, RUNNING, 0, 0);
        rate.transition(RUNNING, PAUSED, 4096, 4 * SECOND);
        assertEquals(Duration.ofSeconds(4), rate.elapsed(PAUSED, 99 * SECOND));
        rate.transition(PAUSED, RUNNING, 8192, 100 * SECOND);
        assertEquals(0.0, running(8192, 101).cellsPerSecond());
        assertEquals(256.0, running(8704, 102).cellsPerSecond());
    }

    @Test void checkpointRetryPreservesWorkAndExcludesTimeSpentSaving() {
        rate.transition(IDLE, RUNNING, 512, 0);
        rate.transition(RUNNING, SAVING, 1024, 2 * SECOND);
        rate.transition(SAVING, RUNNING, 1024, 20 * SECOND);
        assertEquals(Duration.ofSeconds(4), running(1536, 22).elapsed());
        assertEquals(256.0, running(1536, 22).cellsPerSecond());
        assertEquals(0.0, running(511, 22).cellsPerSecond());
    }
}
