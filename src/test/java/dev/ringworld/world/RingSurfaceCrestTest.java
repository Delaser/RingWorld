package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingSurfaceCrestTest {
    @Test
    void narrowSupportUsesHigherAdjacentFloor() {
        assertEquals(46, RingSurfaceMesh.crestDrop(120, 74, 65));
        assertEquals(46, RingSurfaceMesh.crestDrop(120, 65, 74));
    }

    @Test
    void cliffsPlateausAndOrdinarySlopesKeepTheirSurface() {
        assertEquals(0, RingSurfaceMesh.crestDrop(120, 74, 120));
        assertEquals(0, RingSurfaceMesh.crestDrop(120, 92, 63));
        assertEquals(0, RingSurfaceMesh.crestDrop(85, 74, 65));
        assertEquals(0, RingSurfaceMesh.crestDrop(63, 63, 63));
    }

    @Test
    void twoShouldersAndADeckAcrossTheSeamUseOneFloor() {
        float[] y = new float[10 * 9];
        java.util.Arrays.fill(y, 63);
        // Keep the duplicate end column deliberately different to expose incorrect indexing.
        for (int row = 0; row <= 8; row++) {
            y[row * 10 + 8] = 92;
            y[row * 10] = 120;
            y[row * 10 + 1] = 88;
            y[row * 10 + 9] = 255;
        }
        assertEquals(29, RingSurfaceMesh.underlayDrop(y, 10, 8, 8, 4));
        assertEquals(57, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 4));
        assertEquals(25, RingSurfaceMesh.underlayDrop(y, 10, 8, 1, 4));
        assertEquals(0, RingSurfaceMesh.underlayDrop(y, 10, 8, 2, 4));
    }

    @Test
    void finiteRimIsNotAFloorAndBroadPlateauSurvives() {
        float[] y = new float[10 * 9];
        java.util.Arrays.fill(y, 63);
        java.util.Arrays.fill(y, 10, 40, 120);
        assertEquals(0, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 2));
        java.util.Arrays.fill(y, 10, 20, 63);
        assertEquals(57, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 2));
        java.util.Arrays.fill(y, 20, 60, 120);
        for (int z = 2; z < 6; z++) assertEquals(0, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, z));
    }

    @Test
    void shorelineRidgeNeedsTransverseSupportAndTwoSteepBanks() {
        float[] y = new float[10 * 9];
        for (int i = 0; i < y.length; i++) y[i] = i < 40 ? 63 : 91;
        java.util.Arrays.fill(y, 46, 49, 63);
        y[40] = 121;
        assertEquals(0, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 4));
        java.util.Arrays.fill(y, 40, 50, 121);
        assertEquals(30, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 4));
        java.util.Arrays.fill(y, 50, 90, 121);
        assertEquals(0, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 4));
    }
}
