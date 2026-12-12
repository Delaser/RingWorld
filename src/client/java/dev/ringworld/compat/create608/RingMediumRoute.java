package dev.ringworld.compat.create608;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.IntBinaryOperator;

/** Closed route and sight line survey for the isolated Medium filming world. */
final class RingMediumRoute {
    static final int LENGTH = 16384;
    static final int LEG = 2048;
    static final int RUN = 28;
    private static final int STEP = 64;
    private static final int START = -12;
    private static final int LEVELS = 19;
    private static final int MID = LEVELS / 2;

    private RingMediumRoute() {}

    // Solve the whole lap together so the last turn can meet the yard tangent.
    // Prefer shallow water beside a beach over either deep water or a forest cut.
    static int[][] survey(IntBinaryOperator height, IntBinaryOperator water) {
        double[] cost = new double[LEVELS];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        cost[MID] = 0;
        int[][] previous = new int[LENGTH / STEP][LEVELS];
        for (int step = 0; step < previous.length; step++) {
            int x = step * STEP;
            int local = x % LEG;
            boolean station = local >= 64 && local <= 192;
            boolean passing = local >= 640 && local <= 768;
            boolean yard = x < 64 || x >= LENGTH - 128;
            double[] next = new double[LEVELS];
            Arrays.fill(next, Double.POSITIVE_INFINITY);
            for (int i = 0; i < LEVELS; i++) {
                if (!Double.isFinite(cost[i])) continue;
                for (int j = Math.max(0,i-1); j <= Math.min(LEVELS-1,i+1); j++) {
                    if ((station || passing || yard) && i != j) continue;
                    if (yard && j != MID) continue;
                    double score = cost[i] + (i == j ? 0 : 20);
                    for (int dx = 0; dx < STEP; dx += 4) {
                        double u = Math.min(1,dx/(double)RUN);
                        int z = START + (int)Math.round(8*(i-MID+(j-i)*u*u*(3-2*u)));
                        int X = x+dx;
                        int y = height.applyAsInt(X,z);
                        boolean wet = water.applyAsInt(X,z) > 0;
                        boolean shore = (water.applyAsInt(X,z-12)>0) != (water.applyAsInt(X,z+12)>0);
                        score += .5 * Math.abs(y-63) + 2 * Math.max(0,y-68)
                                + (wet ? 0 : 2) + (shore ? 0 : 3)
                                + 0.35 * Math.max(0,height.applyAsInt(X,z-5)-66)
                                + 0.35 * Math.max(0,height.applyAsInt(X,z+5)-66);
                    }
                    if (score < next[j]) {
                        next[j] = score;
                        previous[step][j] = i;
                    }
                }
            }
            cost = next;
        }
        if (!Double.isFinite(cost[MID])) throw new IllegalStateException("Unable to close shoreline railway");
        var turns = new ArrayList<int[]>();
        int j = MID;
        for (int s = previous.length - 1; s >= 0; s--) {
            int i = previous[s][j];
            if (i != j) turns.add(0,new int[]{s * STEP, START + 8*(j-MID)});
            j = i;
        }
        return turns.toArray(int[][]::new);
    }

    private static final int[] ANGLES = {139, 173, 212, 254, 270, 287, 310, 357, 414, 451, 462, 499};
    private static final int[] HEIGHTS = {18, 12, 21, 14, 11, 16, 29, 33, 18, 12, 17, 18};
    private static double smooth(double t) { return t*t*(3-2*t); }
    static double angle(double x) { return interpolate(ANGLES,x,true); }
    static double elevation(double x) { return interpolate(HEIGHTS,x,false); }
    private static double interpolate(int[] values,double front,boolean yaw) {
        double section = (front-192) / LEG;
        int turn = (int)Math.floor(section);
        double position = (section-turn)*(values.length-1);
        int n = Math.min((int)position,values.length-2);
        return (yaw ? turn*360 : 0) + values[n] + smooth(position-n)*(values[n+1]-values[n]);
    }
}
