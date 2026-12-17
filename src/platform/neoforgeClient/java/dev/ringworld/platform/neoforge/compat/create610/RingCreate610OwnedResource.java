package dev.ringworld.platform.neoforge.compat.create610;

import java.util.Objects;
import java.util.function.Consumer;

/** Flywheel-free identity ownership and exception-preserving cleanup primitive. */
final class RingCreate610OwnedResource<T> {
    private final T value;
    private final Consumer<T> cleanup;
    private boolean deleted;

    RingCreate610OwnedResource(T value, Consumer<T> initialize, Consumer<T> cleanup) {
        this.value = Objects.requireNonNull(value, "value");
        this.cleanup = Objects.requireNonNull(cleanup, "cleanup");
        try {
            initialize.accept(value);
        } catch (RuntimeException | Error failure) {
            try {
                cleanup.accept(value);
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            deleted = true;
            throw failure;
        }
    }

    T value() {
        if (deleted) throw new IllegalStateException("owned resource is deleted");
        return value;
    }

    void delete() {
        if (deleted) return;
        deleted = true;
        cleanup.accept(value);
    }

    void deleteSuppressing(Throwable primary) {
        try {
            delete();
        } catch (RuntimeException | Error cleanupFailure) {
            primary.addSuppressed(cleanupFailure);
        }
    }

    boolean deleted() {
        return deleted;
    }
}
