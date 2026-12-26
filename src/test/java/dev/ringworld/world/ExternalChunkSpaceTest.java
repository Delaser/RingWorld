package dev.ringworld.world;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ExternalChunkSpaceTest {
    public static String getShipManagingPos(Level level, int x, int z) {
        return x == -1791873 && z == 768127 ? "owned" : null;
    }

    @Test void requirePositiveClaimForTheExactPairOfChunkCoordinates() {
        var provider = ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, String.class);
        assertTrue(provider.owns(null, -1791873, 768127));
        assertFalse(provider.owns(null, -1791872, 768127));
        assertFalse(provider.owns(null, -1791873, 768128));
        assertFalse(provider.owns(null, 127, 768127));
    }

    @Test void requireExactApiDescriptor() {
        assertThrows(IllegalStateException.class, () -> ExternalChunkSpace.bind(ExternalChunkSpaceTest.class, Object.class));
    }
}
