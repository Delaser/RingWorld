package dev.ringworld.client.compat;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SodiumChartTrackerTest {
    @Test void onlyAnUnmodifiedClientCanShiftWithoutTheTrackerAccessor() {
        Object vanilla = new Object();
        var participant = SodiumChartTracker.resolve(vanilla, false);
        assertNotNull(participant);
        participant.ringworld$shiftChart(new RingChartShift(65536, 0));
        assertNull(SodiumChartTracker.resolve(vanilla, true));
    }

    @Test void rejectUnknownOrUnavailableTrackersBeforeStartingTheShift() {
        assertNull(SodiumChartTracker.resolve(new Level(new Object()), true));
        assertNull(SodiumChartTracker.resolve(new Level(null), true));
        assertNull(SodiumChartTracker.resolve(new Broken(), true));
        assertNull(SodiumChartTracker.resolve(new Global(), true));
    }

    @Test void pickTheTrackerOwnedByThisLevel() {
        ChartParticipant expected = shift -> { };
        assertSame(expected, SodiumChartTracker.resolve(new Level(expected), true));
    }

    record Level(Object tracker) {
        public Object sodium$getTracker() { return tracker; }
    }

    static final class Broken {
        public Object sodium$getTracker() { throw new IllegalStateException(); }
    }

    static final class Global {
        public static ChartParticipant sodium$getTracker() { return shift -> { }; }
    }
}
