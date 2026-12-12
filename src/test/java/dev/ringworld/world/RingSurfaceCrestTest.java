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
}
