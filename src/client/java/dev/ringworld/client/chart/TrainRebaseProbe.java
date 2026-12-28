package dev.ringworld.client.chart;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** Only called by the opt-in Create timetable fixture. Seed one distant
 * presentation lap while moving, then let the regular client tick rebase it. */
public final class TrainRebaseProbe {
    private final boolean enabled = Boolean.getBoolean("ringworld.testTrainRebase");
    private double last = Double.NaN;
    private int displacement;
    private boolean returned;
    private double seat;
    private int expectedShift;

    public void observe(Minecraft client, Entity engine, boolean northSouth) {
        if (!enabled) return;
        var ring = ClientRingState.terrainGeometry();
        double now = northSouth ? engine.getZ() : engine.getX();
        double step = Double.isNaN(last) ? 0 : northSouth ? ring.deltaZ(last, now)
                : ring.shortestCircumferenceDelta(last, now);
        double raw = now - last;
        last = now;
        double rider = northSouth ? client.player.getZ() : client.player.getX();
        if (displacement != 0) {
            if (Math.abs(step) > 4) throw new IllegalStateException("Carriage jumped " + step);
            if (client.player.getVehicle() != engine || Math.abs(rider - now - seat) > .05) {
                throw new IllegalStateException("Rider moved relative to carriage");
            }
            if (Math.abs(raw - step) > 1e-5) {
                if (returned || Math.abs(raw - step - expectedShift) > 1e-5) {
                    throw new IllegalStateException("Unexpected change of origin " + (raw - step));
                }
                returned = true;
                RingWorldMod.LOGGER.info("[rebase] train returned at {} shift={} step={} rider={}",
                        now, expectedShift, step, client.player.position());
            }
            return;
        }
        if (Math.abs(step) < .35 || client.player.getVehicle() != engine) return;
        int grid = ((ChartGrid) client.levelRenderer).ringworld$grid();
        if (grid <= 0) return;
        int unit = grid * (northSouth ? ring.widthBlocks() : ring.circumferenceBlocks());
        displacement = (int) Math.copySign(unit * (2 + 65536 / unit), now);
        var shift = northSouth ? new RingChartShift(0, displacement) : new RingChartShift(displacement, 0);
        seat = rider - now;
        var expected = RingChartShift.plan(ring, client.player.getX() + shift.dx(),
                client.player.getZ() + shift.dz(), grid);
        expectedShift = northSouth ? expected.dz() : expected.dx();
        if (expectedShift == 0) throw new IllegalStateException("Probe did not cross the rebase threshold");
        ClientChartRebase.apply(client, shift);
        double delta = (northSouth ? engine.getZ() : engine.getX()) - now;
        if (delta == 0) {
            displacement = 0;
            return;
        }
        last = now + displacement;
        if (Math.abs(delta - displacement) > 1e-6) throw new IllegalStateException("Engine did not shift");
        RingWorldMod.LOGGER.info("[rebase] train shifted {} step={} rider={}",
                displacement, step, client.player.position());
    }

    public void verify() {
        if (enabled && !returned) throw new IllegalStateException("No moving train rebase");
    }
}
