package dev.ringworld.client.compat;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SodiumChartTrackerTest {
    @Test void onlyWaitForFirstCullAfterARebaseOnTheRightLevel() {
        var refresh = new SodiumChartTracker.Refresh<Object>();
        var main = new Object();
        var other = new Object();
        assertFalse(refresh.begin(main));
        refresh.request(main);
        assertFalse(refresh.begin(other));
        assertFalse(refresh.takeCull(main));
        assertTrue(refresh.begin(main));
        assertTrue(refresh.awaitingCull(main));
        assertFalse(refresh.takeCull(other));
        assertTrue(refresh.takeCull(main));
        assertFalse(refresh.takeCull(main));
        assertFalse(refresh.begin(main));

        // No optional culling hook on an older renderer.
        refresh.request(main);
        assertTrue(refresh.begin(main));
        assertFalse(refresh.begin(main));
        assertFalse(refresh.takeCull(main));
    }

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
