package dev.ringworld.client;

import dev.ringworld.world.RingGeometry;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MultiplayerSeamWalkTest {
    @ParameterizedTest
    @CsvSource({"-2052, -2047.75", "-4, 0.25", "2044, 2048.25"})
    void walkFinishesOnePacketStepBeyondTheSeam(double startX, double expectedTargetX) {
        var geometry = new RingGeometry(256, 2048);
        assertEquals(expectedTargetX, MultiplayerTestClient.seamWalkTargetX(geometry, startX));
    }
}
