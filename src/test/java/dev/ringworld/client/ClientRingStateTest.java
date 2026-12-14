package dev.ringworld.client;

import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingTerrainNoiseMapping;
import dev.ringworld.world.RingWallStyle;
import dev.ringworld.world.RingWorldSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientRingStateTest {
    @Test
    void atlasMetadataIsCheckedBeforeAllocatingOrReplacingASession() {
        var ring = new RingGeometry(128, 2048);
        assertTrue(new RingTerrainAtlasMetadataPayload(8, 8, 256, 16, 16, 0, false, 0, 0).matches(ring));
        assertTrue(new RingTerrainAtlasMetadataPayload(8, 8, 256, 16, 16, 4096, true, 1, 9).matches(ring));
        for (int step : new int[]{-1, 0, 3, 32}) {
            assertFalse(new RingTerrainAtlasMetadataPayload(8, step, 256, 16, 16, 0, false, 0, 0).matches(ring));
        }
        for (int count : new int[]{-1, 4096, 4097}) {
            assertFalse(new RingTerrainAtlasMetadataPayload(8, 8, 256, 16, 16, count, false, 0, 0).matches(ring));
        }
        assertFalse(new RingTerrainAtlasMetadataPayload(8, 8, 256, 16, 16, 1, true, 0, 0).matches(ring));
        assertFalse(new RingTerrainAtlasMetadataPayload(8, 8, 255, 16, 16, 1, false, 0, 0).matches(ring));
        assertFalse(new RingTerrainAtlasMetadataPayload(8, 1, 65536, 65536, 16, 0, false, 0, 0)
                .matches(new RingGeometry(65536, 65536)));
    }

    @AfterEach
    void clearSessionState() {
        ClientRingState.clear();
    }

    @Test
    void clearRestoresServerOwnedAppearanceDefaultsBeforeAnotherWorldCanLoad() {
        RingWallStyle wallStyle = RingWallStyle.Preset.INDUSTRIAL_SUPERSTRUCTURE.style();
        RingSkyProfile skyProfile = new RingSkyProfile(
                RingSkyProfile.Backdrop.NIGHT, RingSkyProfile.LightSource.NONE,
                RingSkyProfile.FORMAT_VERSION);
        ClientRingState.set(new RingGeometry(128, 2_048), 160, 64,
                RingTerrainNoiseMapping.CURRENT, wallStyle, skyProfile,
                0x5EEDL, RingWorldSettings.FORMAT_VERSION, 0x1234L);

        assertEquals(wallStyle, ClientRingState.wallStyle());
        assertEquals(skyProfile, ClientRingState.skyProfile());

        ClientRingState.clear();

        assertTrue(ClientRingState.sessionCleared());
        assertEquals(RingWallStyle.LEGACY, ClientRingState.wallStyle());
        assertEquals(RingSkyProfile.DEFAULT, ClientRingState.skyProfile());
    }
}
