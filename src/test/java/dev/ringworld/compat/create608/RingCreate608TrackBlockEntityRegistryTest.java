package dev.ringworld.compat.create608;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingGeometry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RingCreate608TrackBlockEntityRegistryTest {
    private final FakeOwner first = new FakeOwner();
    private final FakeOwner second = new FakeOwner();

    @AfterEach
    void cleanRegistry() {
        RingCreate608TrackBlockEntityRegistry.unregister(first);
        RingCreate608TrackBlockEntityRegistry.unregister(second);
        assertEquals(0, RingCreate608TrackBlockEntityRegistry.ownerCount());
    }

    @Test
    void counterpartUnloadAndReloadUsesIdentityNotPosition() {
        RingCreate608TrackBlockEntityRegistry.register(first);
        RingCreate608TrackBlockEntityRegistry.register(second);
        RingCreate608TrackBlockEntityRegistry.reconcile(geometry());
        assertEquals(1, first.reconciles);
        assertEquals(1, second.reconciles);

        RingCreate608TrackBlockEntityRegistry.unregister(second);
        RingCreate608TrackBlockEntityRegistry.reconcile(geometry());
        assertEquals(2, first.reconciles);
        assertEquals(1, second.reconciles);

        FakeOwner replacement = new FakeOwner();
        RingCreate608TrackBlockEntityRegistry.register(replacement);
        RingCreate608TrackBlockEntityRegistry.reconcile(geometry());
        assertEquals(3, first.reconciles);
        assertEquals(1, replacement.reconciles);
        RingCreate608TrackBlockEntityRegistry.unregister(replacement);
    }

    @Test
    void reconciliationAttemptsEveryOwnerAndRetainsIdentityMembership() {
        RuntimeException primary = new RuntimeException("first");
        RuntimeException follower = new RuntimeException("second");
        first.reconcileFailure = primary;
        second.reconcileFailure = follower;
        RingCreate608TrackBlockEntityRegistry.register(first);
        RingCreate608TrackBlockEntityRegistry.register(second);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> RingCreate608TrackBlockEntityRegistry.reconcile(geometry()));
        assertEquals(1, thrown.getSuppressed().length);
        if (thrown == primary) assertSame(follower, thrown.getSuppressed()[0]);
        else {
            assertSame(follower, thrown);
            assertSame(primary, thrown.getSuppressed()[0]);
        }
        assertEquals(1, first.reconciles);
        assertEquals(1, second.reconciles);
        assertEquals(2, RingCreate608TrackBlockEntityRegistry.ownerCount());
    }

    @Test
    void quarantineAttemptsEveryOwnerWithoutDroppingRegistry() {
        RuntimeException primary = new RuntimeException("first");
        RuntimeException follower = new RuntimeException("second");
        first.quarantineFailure = primary;
        second.quarantineFailure = follower;
        RingCreate608TrackBlockEntityRegistry.register(first);
        RingCreate608TrackBlockEntityRegistry.register(second);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                RingCreate608TrackBlockEntityRegistry::quarantineBeforeGeometryClear);
        assertEquals(1, thrown.getSuppressed().length);
        if (thrown == primary) assertSame(follower, thrown.getSuppressed()[0]);
        else {
            assertSame(follower, thrown);
            assertSame(primary, thrown.getSuppressed()[0]);
        }
        assertEquals(1, first.quarantines);
        assertEquals(1, second.quarantines);
        assertEquals(2, RingCreate608TrackBlockEntityRegistry.ownerCount());
    }

    private static RingGeometry geometry() {
        return new RingGeometry(416, 2_048);
    }

    private static final class FakeOwner implements RingCreate608TrackBlockEntityAccess {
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
