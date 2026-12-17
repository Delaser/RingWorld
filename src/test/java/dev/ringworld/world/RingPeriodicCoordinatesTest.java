package dev.ringworld.world;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RingPeriodicCoordinatesTest {
    @Test
    void matchesOriginalRoundingAtSeamsTiesAndMultipleLaps() {
        var random = new Random(32207);
        for (int c : new int[]{2048, 4112, 16384, 65536}) {
            var ring = new RingGeometry(256,c);
            for (double x : new double[]{0.0,-0.0,Double.MIN_VALUE,-Double.MIN_VALUE,0.25,c/2.0,
                    c-0.125,Math.nextDown((double)c),c,c+1,-1.0,Double.NaN,Double.POSITIVE_INFINITY}) {
                for (int i=-5;i<=5;i++) {
                    double tie = x+c*i*0.5;
                    check(ring,x,Math.nextDown(tie));
                    check(ring,x,tie);
                    check(ring,x,Math.nextUp(tie));
                }
            }
            for (int i=0;i<20000;i++) {
                double x = random.nextDouble()*c;
                check(ring,x, x+random.nextDouble()*80-40);
                check(ring,x+(i%9-4)*c,random.nextDouble()*c*10-5*c);
            }
        }
    }

    private static void check(RingGeometry ring, double x, double reference) {
        double circumference = ring.circumferenceBlocks();
        double wrapped = x % circumference;
        if (wrapped<0) wrapped+=circumference;
        double expected=wrapped+Math.rint((reference-wrapped)/circumference)*circumference;
        assertEquals(Double.doubleToLongBits(expected),Double.doubleToLongBits(ring.nearestImageX(x, reference)));
    }
}
