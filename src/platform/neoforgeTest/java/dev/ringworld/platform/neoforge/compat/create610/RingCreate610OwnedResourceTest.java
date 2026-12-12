package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class RingCreate610OwnedResourceTest {
    @Test
    void ownsOneIdentityAndDeletesOnce() {
        Object identity = new Object();
        AtomicInteger initialized = new AtomicInteger();
        AtomicInteger deleted = new AtomicInteger();
        RingCreate610OwnedResource<Object> owned = new RingCreate610OwnedResource<>(
                identity, ignored -> initialized.incrementAndGet(),
                ignored -> deleted.incrementAndGet());

        assertSame(identity, owned.value());
        assertEquals(1, initialized.get());
        owned.delete();
        owned.delete();
        assertEquals(1, deleted.get());
        assertTrue(owned.deleted());
        assertThrows(IllegalStateException.class, owned::value);
    }

    @Test
    void initializationFailureCleansProvisionalAndPreservesSuppressedFailure() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new RingCreate610OwnedResource<>(new Object(),
                        ignored -> { throw new IllegalStateException("initialize"); },
                        ignored -> { throw new IllegalArgumentException("cleanup"); }));
        assertEquals("initialize", failure.getMessage());
        assertEquals(1, failure.getSuppressed().length);
        assertEquals("cleanup", failure.getSuppressed()[0].getMessage());
    }

    @Test
    void primaryFailureRemainsPrimaryWhenDeleteAlsoFails() {
        RingCreate610OwnedResource<Object> owned = new RingCreate610OwnedResource<>(
                new Object(), ignored -> { },
                ignored -> { throw new IllegalArgumentException("cleanup"); });
        IllegalStateException primary = new IllegalStateException("native");
        owned.deleteSuppressing(primary);
        assertTrue(owned.deleted());
        assertEquals(1, primary.getSuppressed().length);
        assertEquals("cleanup", primary.getSuppressed()[0].getMessage());
    }
}
