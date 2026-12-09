package dev.ringworld.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class C2meRingPeriodTest {
    private static final class Period implements C2meRingPeriod {
        private int chunks;
        @Override public int ringworld$period() { return chunks; }
        @Override public void ringworld$setPeriod(int chunks) { this.chunks = chunks; }
    }

    @Test
    void aliasesShareTheHolderAndLockCoordinatesOnlyInPeriodicWorlds() {
        Period period = new Period();
        assertEquals(-1, period.ringworld$canonicalX(-1));
        assertEquals(128, period.ringworld$canonicalX(128));
        period.ringworld$setPeriod(128);
        assertEquals(127, period.ringworld$canonicalX(127));
        assertEquals(127, period.ringworld$canonicalX(-1));
        assertEquals(127, period.ringworld$canonicalX(383));
        assertEquals(0, period.ringworld$canonicalX(128));
    }
}
