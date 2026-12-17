package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import java.lang.ref.WeakReference;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class C2meRingPeriodTest {
    private static final class Period implements C2meRingPeriod {
        private Chart chart;
        @Override public Chart ringworld$chart() { return chart; }
        @Override public void ringworld$setChart(Chart chart) { this.chart = chart; }
    }

    @Test void dependenciesHoldersAndLocksUseTheSameWorldWithoutTouchingOtherSchedulers() {
        var world = new RingGeometry(128, 2048);
        var ordinary = new Period();
        var scheduler = new Period();
        var holder = new Period();
        var locks = new Period();
        for (var geometry : new RingGeometry[]{world, world.netherTorus()}) {
            scheduler.ringworld$setChart(new C2meRingPeriod.Chart(geometry, new WeakReference<>(null)));
            holder.ringworld$setChart(scheduler.ringworld$chart());
            locks.ringworld$setChart(scheduler.ringworld$chart());
            for (int x : new int[]{-129, -6, -1, 0, 127, 128, 383}) {
                var pos = new ChunkPos(x, -1);
                var expected = new ChunkPos(Math.floorMod(x, 128), geometry.toroidal() ? 63 : -1);
                assertSame(pos, ordinary.ringworld$canonical(pos));
                assertEquals(expected, holder.ringworld$canonical(pos));
                assertEquals(expected, scheduler.ringworld$canonical(pos));
                assertEquals(expected.toLong(), locks.ringworld$canonical(pos.toLong()));
                assertSame(expected, holder.ringworld$canonical(expected));
            }
            assertEquals(ChunkPos.INVALID_CHUNK_POS, locks.ringworld$canonical(ChunkPos.INVALID_CHUNK_POS));
        }
    }
}
