package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingGeometry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Main-thread identity registry; no BlockPos or geometry is retained. */
public final class RingCreate610TrackBlockEntityRegistry {
    private static final Set<RingCreate610TrackBlockEntityAccess> OWNERS =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private RingCreate610TrackBlockEntityRegistry() { }

    public static void register(RingCreate610TrackBlockEntityAccess owner) {
        OWNERS.add(owner);
    }

    public static void unregister(RingCreate610TrackBlockEntityAccess owner) {
        OWNERS.remove(owner);
    }

    public static void reconcile(RingGeometry geometry) {
        RuntimeException aggregate = null;
        for (RingCreate610TrackBlockEntityAccess owner : new ArrayList<>(OWNERS)) {
            try {
                owner.ringworld$reconcileTrackConnections(geometry);
            } catch (RuntimeException failure) {
                aggregate = append(aggregate, failure);
            }
        }
        if (aggregate != null) throw aggregate;
    }

    public static void quarantineBeforeGeometryClear() {
        RuntimeException aggregate = null;
        for (RingCreate610TrackBlockEntityAccess owner : new ArrayList<>(OWNERS)) {
            try {
                owner.ringworld$quarantineTrackConnections();
            } catch (RuntimeException failure) {
                aggregate = append(aggregate, failure);
            }
        }
        if (aggregate != null) throw aggregate;
    }

    static int ownerCount() {
        return OWNERS.size();
    }

    private static RuntimeException append(RuntimeException aggregate, RuntimeException failure) {
        if (aggregate == null) return failure;
        aggregate.addSuppressed(failure);
        return aggregate;
    }
}
