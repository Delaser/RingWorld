package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingGeometry;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** Identity-owned lifecycle seam for pending exact-Create track block entities. */
public interface RingCreate610TrackBlockEntityAccess {
    void ringworld$reconcileTrackConnections(RingGeometry geometry);

    void ringworld$quarantineTrackConnections();

    void ringworld$discardTrackConnectionState();

    Set<BlockPos> ringworld$connectionKeys();
}
