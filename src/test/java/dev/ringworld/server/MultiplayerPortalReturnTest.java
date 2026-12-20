package dev.ringworld.server;

import static dev.ringworld.server.RingWorldExtendedMultiplayerTest.expectedNetherReturn;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class MultiplayerPortalReturnTest {
    private static final BlockPos SOURCE = new BlockPos(2040, 120, 3);
    private static final BlockPos SCALED = new BlockPos(1035, 80, 185);

    @Test void linkedTorusReturnsToTheFrameEvenAfterTheFourLapProbe() {
        assertEquals(SOURCE, expectedNetherReturn(true, SOURCE, SCALED, new BlockPos(2040, 120, 3)));
        assertNull(expectedNetherReturn(true, SOURCE, SCALED, null));
        assertNull(expectedNetherReturn(true, SOURCE, SCALED, SCALED));
    }

    @Test void ordinaryNetherStillRequiresTheScaledRimTarget() {
        assertEquals(SCALED, expectedNetherReturn(false, SOURCE, SCALED, null));
    }
}
