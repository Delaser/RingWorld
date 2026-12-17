package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingSurfaceCrestTest {
    @Test
    void unevenDeckByRimUsesSameHigherBankForBothRows() {
        float[] y = new float[10 * 9];
        java.util.Arrays.fill(y, 21);
        java.util.Arrays.fill(y, 20, 30, 148);
        java.util.Arrays.fill(y, 30, 40, 121);
        java.util.Arrays.fill(y, 40, y.length, 54);
        assertEquals(94, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 2));
        assertEquals(67, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 3));
        java.util.Arrays.fill(y, 10, 20, 148);
        assertEquals(0, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 2));
    }

    @Test
    void pairedShouldersAcrossPeriodicJoinIgnoreDuplicateColumn() {
        float[] y = new float[10 * 9];
        for (int i = 0; i < y.length; i += 10) {
            java.util.Arrays.fill(y, i, i + 5, 54);
            java.util.Arrays.fill(y, i + 5, i + 9, 21);
            y[i + 8] = 148;
            y[i] = 121;
            y[i + 9] = 255;
        }
        assertEquals(94, RingSurfaceMesh.underlayDrop(y, 10, 8, 8, 4));
        assertEquals(67, RingSurfaceMesh.underlayDrop(y, 10, 8, 0, 4));
    }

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

    @Test
    void staggeredDeckAboveUnequalBanksKeepsBothEndsBelowTheLiveSurface() {
        float[] y = new float[11 * 6];
        float[][] rows = {
            {22,22,21,20,20,19,19,27,19,28},
            {22,22,21,20,20,20,22,37,29,36},
            {21,74,145,114,52,148,148,149,149,127},
            {89,69,120,89,21,20,63,63,63,63},
            {22,41,53,21,21,19,63,63,63,63}
        };
        for (int z = 0; z < rows.length; z++) System.arraycopy(rows[z], 0, y, z * 11, 10);
        for (int x : new int[]{2, 3, 5, 6, 7, 8, 9}) {
            assertTrue(y[22 + x] - RingSurfaceMesh.underlayDrop(y, 11, 5, x, 2) <= 63, "x=" + x);
        }
        assertTrue(y[35] - RingSurfaceMesh.underlayDrop(y, 11, 5, 2, 3) <= 63);
    }
}
