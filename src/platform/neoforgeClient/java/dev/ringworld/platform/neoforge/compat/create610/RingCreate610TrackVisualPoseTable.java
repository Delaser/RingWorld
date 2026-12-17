package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingGeometry;
import java.util.IdentityHashMap;
import java.util.function.Consumer;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Identity-owned native poses for one exact TrackVisual generation. */
public final class RingCreate610TrackVisualPoseTable<I> {
    public interface Access<I> {
        Matrix4fc pose(I instance);
        void apply(I instance, Matrix4fc pose);
    }

    private static final class Entry {
        private final Matrix4f nativePose;
        private final Matrix4f curvedPose = new Matrix4f();

        private Entry(Matrix4fc nativePose) {
            this.nativePose = new Matrix4f(nativePose);
        }
    }

    private IdentityHashMap<I, Entry> entries = new IdentityHashMap<>();
    private long captures;
    private long frames;
    private long transformed;
    private long malformed;
    private int lastFrameTransformed;
    private int lastFrameMalformed;

    /** Recaptures a complete generation and drops stale identities untouched. */
    public void capture(Consumer<Consumer<I>> collector, Access<I> access) {
        IdentityHashMap<I, Entry> replacement = new IdentityHashMap<>();
        collector.accept(instance -> {
            if (instance == null)
                throw new IllegalStateException("TrackVisual emitted a null instance");
            if (replacement.containsKey(instance))
                throw new IllegalStateException(
                        "TrackVisual emitted the same instance identity more than once");
            Matrix4fc pose = access.pose(instance);
            if (pose == null)
                throw new IllegalStateException("TrackVisual instance has no native pose");
            replacement.put(instance, new Entry(pose));
        });
        entries = replacement;
        captures++;
    }

    /** Captures only the exact expected runtime instance type, without partial replacement. */
    public void captureExact(
            Consumer<Consumer<Object>> collector, Class<I> expectedType, Access<I> access) {
        if (collector == null || expectedType == null || access == null)
            throw new IllegalArgumentException("TrackVisual capture inputs must be non-null");
        capture(consumer -> collector.accept(instance -> {
            if (!expectedType.isInstance(instance))
                throw new IllegalStateException(
                        "TrackVisual emitted unsupported instance type "
                                + (instance == null ? "null" : instance.getClass().getName()));
            consumer.accept(expectedType.cast(instance));
        }), access);
    }

    /** Restores native Create poses before Create update/delete code observes them. */
    public void restoreNative(Access<I> access) {
        entries.forEach((instance, entry) -> access.apply(instance, entry.nativePose));
    }

    /** Restores all native poses, dropping retained identities if restoration fails. */
    public void restoreNativeOrClear(Access<I> access) {
        try {
            restoreNative(access);
        } catch (RuntimeException | Error failure) {
            clearSuppressed(failure);
            throw failure;
        }
    }

    /** Restores native poses, then drops identities owned by a stale/foreign visual. */
    public void restoreNativeAndClear(Access<I> access) {
        try {
            restoreNative(access);
        } catch (RuntimeException | Error failure) {
            clearSuppressed(failure);
            throw failure;
        }
        clear();
    }

    /** Runs native Create update against restored poses and atomically captures its new generation. */
    public int updateNative(
            Access<I> access, Runnable nativeUpdate,
            Consumer<Consumer<Object>> collector, Class<I> expectedType) {
        try {
            restoreNative(access);
            nativeUpdate.run();
            int priorInstances = entries.size();
            captureExact(collector, expectedType, access);
            return priorInstances;
        } catch (RuntimeException | Error failure) {
            clearSuppressed(failure);
            throw failure;
        }
    }

    /** Runs native Create deletion against restored poses and never retains deleted identities. */
    public int deleteNative(Access<I> access, Runnable nativeDelete) {
        int removed = entries.size();
        try {
            restoreNative(access);
            nativeDelete.run();
        } catch (RuntimeException | Error failure) {
            clearSuppressed(failure);
            throw failure;
        }
        clear();
        return removed;
    }

    /** Curves the retained identities without rebuilding the table or allocating entries. */
    public int curve(
            Access<I> access, Vec3i renderOrigin, Vec3 camera, RingGeometry geometry) {
        frames++;
        int count = 0;
        int invalid = 0;
        for (var mapping : entries.entrySet()) {
            I instance = mapping.getKey();
            Entry entry = mapping.getValue();
            if (!RingCreate610TrackInstanceTransform.setCurved(
                    entry.curvedPose, entry.nativePose, renderOrigin, camera, geometry)) {
                access.apply(instance, entry.nativePose);
                invalid++;
                continue;
            }
            access.apply(instance, entry.curvedPose);
            count++;
        }
        transformed += count;
        malformed += invalid;
        lastFrameTransformed = count;
        lastFrameMalformed = invalid;
        return count;
    }

    public void clear() {
        entries.clear();
    }

    private void clearSuppressed(Throwable primary) {
        try {
            clear();
        } catch (RuntimeException | Error cleanup) {
            primary.addSuppressed(cleanup);
        }
    }

    /** Bounded fixture observation; production render frames never call this. */
    public Snapshot snapshot(Access<I> access) {
        if (entries.isEmpty()) return new Snapshot(0, captures, frames, transformed,
                malformed, lastFrameTransformed, lastFrameMalformed,
                null, null, null);
        var first = entries.entrySet().iterator().next();
        return new Snapshot(entries.size(), captures, frames, transformed,
                malformed, lastFrameTransformed, lastFrameMalformed,
                new Matrix4f(first.getValue().nativePose),
                new Matrix4f(first.getValue().curvedPose),
                new Matrix4f(access.pose(first.getKey())));
    }

    public int size() { return entries.size(); }
    public long captures() { return captures; }
    public long frames() { return frames; }
    public long transformed() { return transformed; }
    public long malformed() { return malformed; }
    public int lastFrameTransformed() { return lastFrameTransformed; }
    public int lastFrameMalformed() { return lastFrameMalformed; }

    public record Snapshot(
            int instances, long captures, long frames, long transformed,
            long malformed, int lastFrameTransformed, int lastFrameMalformed,
            Matrix4f nativePose, Matrix4f curvedPose, Matrix4f appliedPose) { }
}
