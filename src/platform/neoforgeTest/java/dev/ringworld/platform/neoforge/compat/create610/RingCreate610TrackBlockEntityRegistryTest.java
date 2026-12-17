package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingGeometry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RingCreate610TrackBlockEntityRegistryTest {
    private final FakeOwner first = new FakeOwner();
    private final FakeOwner second = new FakeOwner();

    @AfterEach
    void cleanRegistry() {
        RingCreate610TrackBlockEntityRegistry.unregister(first);
        RingCreate610TrackBlockEntityRegistry.unregister(second);
        assertEquals(0, RingCreate610TrackBlockEntityRegistry.ownerCount());
    }

    @Test
    void counterpartUnloadAndReloadUsesIdentityNotPosition() {
        RingCreate610TrackBlockEntityRegistry.register(first);
        RingCreate610TrackBlockEntityRegistry.register(second);
        RingCreate610TrackBlockEntityRegistry.reconcile(geometry());
        assertEquals(1, first.reconciles);
        assertEquals(1, second.reconciles);

        RingCreate610TrackBlockEntityRegistry.unregister(second);
        RingCreate610TrackBlockEntityRegistry.reconcile(geometry());
        assertEquals(2, first.reconciles);
        assertEquals(1, second.reconciles);

        FakeOwner replacement = new FakeOwner();
        RingCreate610TrackBlockEntityRegistry.register(replacement);
        RingCreate610TrackBlockEntityRegistry.reconcile(geometry());
        assertEquals(3, first.reconciles);
        assertEquals(1, replacement.reconciles);
        RingCreate610TrackBlockEntityRegistry.unregister(replacement);
    }

    @Test
    void reconciliationAttemptsEveryOwnerAndRetainsIdentityMembership() {
        RuntimeException primary = new RuntimeException("first");
        RuntimeException follower = new RuntimeException("second");
        first.reconcileFailure = primary;
        second.reconcileFailure = follower;
        RingCreate610TrackBlockEntityRegistry.register(first);
        RingCreate610TrackBlockEntityRegistry.register(second);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> RingCreate610TrackBlockEntityRegistry.reconcile(geometry()));
        assertEquals(1, thrown.getSuppressed().length);
        if (thrown == primary) assertSame(follower, thrown.getSuppressed()[0]);
        else {
            assertSame(follower, thrown);
            assertSame(primary, thrown.getSuppressed()[0]);
        }
        assertEquals(1, first.reconciles);
        assertEquals(1, second.reconciles);
        assertEquals(2, RingCreate610TrackBlockEntityRegistry.ownerCount());
    }

    @Test
    void quarantineAttemptsEveryOwnerWithoutDroppingRegistry() {
        RuntimeException primary = new RuntimeException("first");
        RuntimeException follower = new RuntimeException("second");
        first.quarantineFailure = primary;
        second.quarantineFailure = follower;
        RingCreate610TrackBlockEntityRegistry.register(first);
        RingCreate610TrackBlockEntityRegistry.register(second);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                RingCreate610TrackBlockEntityRegistry::quarantineBeforeGeometryClear);
        assertEquals(1, thrown.getSuppressed().length);
        if (thrown == primary) assertSame(follower, thrown.getSuppressed()[0]);
        else {
            assertSame(follower, thrown);
            assertSame(primary, thrown.getSuppressed()[0]);
        }
        assertEquals(1, first.quarantines);
        assertEquals(1, second.quarantines);
        assertEquals(2, RingCreate610TrackBlockEntityRegistry.ownerCount());
    }

    private static RingGeometry geometry() {
        return new RingGeometry(416, 2_048);
    }

    private static final class FakeOwner implements RingCreate610TrackBlockEntityAccess {
        int reconciles;
        int quarantines;
        RuntimeException reconcileFailure;
        RuntimeException quarantineFailure;

        @Override
        public void ringworld$reconcileTrackConnections(RingGeometry geometry) {
            reconciles++;
            if (reconcileFailure != null) throw reconcileFailure;
        }

        @Override
        public void ringworld$quarantineTrackConnections() {
            quarantines++;
            if (quarantineFailure != null) throw quarantineFailure;
        }

        @Override
        public void ringworld$discardTrackConnectionState() { }

        @Override
        public java.util.Set<net.minecraft.core.BlockPos> ringworld$connectionKeys() {
            return java.util.Set.of();
        }
    }
}
