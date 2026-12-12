package dev.ringworld.platform.neoforge.compat.create610;

import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Property-gated, fixture-only observations of the exact TrackRenderer OFF path. */
public final class RingCreate610TrackRenderDiagnostics {
    public static final String ENABLE_PROPERTY = "ringworld.createCompatTrainRenderAudit";

    private static final ThreadLocal<OffFrame> CURRENT_OFF_FRAME = new ThreadLocal<>();
    private static final ConcurrentMap<Long, OffSnapshot> OFF_SNAPSHOTS =
            new ConcurrentHashMap<>();
    private static final ConcurrentMap<Long, List<Vec3>> OFF_VERTICES =
            new ConcurrentHashMap<>();
    private static final AtomicInteger ACTIVE_FRAMES = new AtomicInteger();
    private static final ConcurrentMap<Long, TrackVisualSnapshot> TRACK_VISUAL_SNAPSHOTS =
            new ConcurrentHashMap<>();
    private static final ConcurrentMap<Long, FrameTiming> TRACK_VISUAL_TIMINGS =
            new ConcurrentHashMap<>();
    private static final Object TRACK_VISUAL_LIFECYCLE_LOCK = new Object();
    private static long trackInstanceCreated;
    private static long trackInstanceDeleted;
    private static int trackInstanceActive;
    private static long trackVisualRetiredTransformed;
    private static int trackVisualPeakInstances;

    private RingCreate610TrackRenderDiagnostics() { }

    public static boolean enabled() {
        return Boolean.getBoolean(ENABLE_PROPERTY);
    }

    public static void beginOffFrame(Object owner, PoseStack poseStack) {
        if (!enabled()) return;
        if (CURRENT_OFF_FRAME.get() != null) {
            throw new IllegalStateException("nested TrackRenderer diagnostic frame");
        }
        try {
            BlockPos position = (BlockPos) owner.getClass().getMethod("getBlockPos").invoke(owner);
            Object rawConnections = owner.getClass().getMethod("getConnections").invoke(owner);
            int connectionCount = ((java.util.Map<?, ?>) rawConnections).size();
            CURRENT_OFF_FRAME.set(new OffFrame(
                    position, System.identityHashCode(owner), connectionCount,
                    new Matrix4f(poseStack.last().pose())));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact TrackBlockEntity diagnostics ABI drift", failure);
        }
        ACTIVE_FRAMES.incrementAndGet();
    }

    public static void recordSupportsVisualization(boolean supported) {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame != null) frame.supportsVisualization = supported;
    }

    public static VertexConsumer wrapSink(RenderType layer, VertexConsumer delegate) {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame == null) return delegate;
        frame.sinkAcquisitions++;
        ShaderInstance shader = frame.entitySpace
                ? GameRenderer.getRendertypeEntityCutoutShader()
                : GameRenderer.getRendertypeCutoutMippedShader();
        if (shader != null) {
            frame.shaderName = shader.getName();
            frame.ringWorldLayout = shader.getUniform("RingWorldLayout") != null;
            frame.chunkOffset = uniform3(shader.CHUNK_OFFSET);
        }
        return new CountingVertexConsumer(delegate, frame);
    }

    public static void recordLayerMapping(
            BlockPos owner, RenderType sourceLayer, RenderType mappedLayer) {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame == null || !frame.owner.equals(owner)) return;
        frame.sourceLayer = sourceLayer.toString();
        frame.mappedLayer = mappedLayer.toString();
        frame.entitySpace = mappedLayer != RenderType.cutoutMipped();
    }

    public static void recordLayerMapping(RenderType sourceLayer, RenderType mappedLayer) {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame == null) return;
        frame.sourceLayer = sourceLayer.toString();
        frame.mappedLayer = mappedLayer.toString();
        frame.entitySpace = mappedLayer != RenderType.cutoutMipped();
    }

    public static void recordIntrinsicPose(
            BlockPos owner, PoseStack incoming, PoseStack intrinsic, Vec3 camera) {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame == null || !frame.owner.equals(owner)) return;
        frame.originalPose = new Matrix4f(incoming.last().pose());
        frame.intrinsicPose = new Matrix4f(intrinsic.last().pose());
        frame.camera = camera;
    }

    public static void beginBezier(Object connection, PoseStack poseStack) {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame == null) return;
        frame.connectionIterations++;
        try {
            if (!(boolean) connection.getClass().getMethod("isPrimary").invoke(connection)) return;
            frame.primaryConnections++;
            frame.segmentCount += (int) connection.getClass()
                    .getMethod("getSegmentCount").invoke(connection);
            frame.bezierPose = new Matrix4f(poseStack.last().pose());
            java.lang.reflect.Method position = connection.getClass()
                    .getMethod("getPosition", double.class);
            frame.curveFirst = (Vec3) position.invoke(connection, 0.0);
            frame.curveMiddle = (Vec3) position.invoke(connection, 0.5);
            frame.curveLast = (Vec3) position.invoke(connection, 1.0);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact BezierConnection diagnostics ABI drift", failure);
        }
    }

    public static void recordSbbCall() {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame != null) frame.sbbCalls++;
    }

    public static void endOffFrame() {
        OffFrame frame = CURRENT_OFF_FRAME.get();
        if (frame == null) return;
        try {
            OFF_SNAPSHOTS.put(frame.owner.asLong(), frame.snapshot());
            OFF_VERTICES.put(frame.owner.asLong(), List.copyOf(frame.emittedVertices));
        } finally {
            CURRENT_OFF_FRAME.remove();
            ACTIVE_FRAMES.decrementAndGet();
        }
    }

    public static OffSnapshot offSnapshot(BlockPos owner) {
        return OFF_SNAPSHOTS.get(owner.asLong());
    }

    /** Returns the nearest exact emitted OFF vertex for fixture-only joint attribution. */
    static Vec3 nearestOffVertex(BlockPos owner, Vec3 target) {
        if (!enabled() || owner == null || target == null) return null;
        List<Vec3> vertices = OFF_VERTICES.get(owner.asLong());
        if (vertices == null || vertices.isEmpty()) return null;
        Vec3 nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (Vec3 vertex : vertices) {
            double distance = vertex.distanceToSqr(target);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = vertex;
            }
        }
        return nearest;
    }

    public static int activeFrames() {
        return ACTIVE_FRAMES.get();
    }

    /** Records allocation-free aggregate TrackVisual state only in the isolated audit. */
    public static void recordTrackVisualFrame(
            BlockPos owner, int visualIdentity, int instances, int transformed,
            long captures, long frames) {
        if (!enabled()) return;
        TRACK_VISUAL_SNAPSHOTS.put(owner.asLong(), new TrackVisualSnapshot(
                owner.immutable(), visualIdentity, instances, transformed, captures, frames));
        synchronized (TRACK_VISUAL_LIFECYCLE_LOCK) {
            int activeInstances = TRACK_VISUAL_SNAPSHOTS.values().stream()
                    .mapToInt(TrackVisualSnapshot::instances).sum();
            trackVisualPeakInstances = Math.max(trackVisualPeakInstances, activeInstances);
        }
        TRACK_VISUAL_TIMINGS.computeIfAbsent(owner.asLong(), ignored -> new FrameTiming())
                .record(System.nanoTime());
    }

    public static TrackVisualSnapshot trackVisualSnapshot(BlockPos owner) {
        return TRACK_VISUAL_SNAPSHOTS.get(owner.asLong());
    }

    public static void recordTrackInstanceCapture(BlockPos owner, int instances) {
        if (!enabled()) return;
        if (instances < 0) throw new IllegalArgumentException("negative TrackVisual capture");
        synchronized (TRACK_VISUAL_LIFECYCLE_LOCK) {
            trackInstanceCreated += instances;
            trackInstanceActive += instances;
            trackVisualPeakInstances = Math.max(trackVisualPeakInstances, trackInstanceActive);
        }
    }

    public static void recordTrackInstanceDelete(BlockPos owner, int visualIdentity, int instances) {
        if (!enabled()) return;
        if (instances < 0) throw new IllegalArgumentException("negative TrackVisual delete");
        synchronized (TRACK_VISUAL_LIFECYCLE_LOCK) {
            trackInstanceDeleted += instances;
            trackInstanceActive -= instances;
            if (trackInstanceActive < 0)
                throw new IllegalStateException("TrackVisual instance lifecycle underflow");
        }
        TrackVisualSnapshot snapshot = TRACK_VISUAL_SNAPSHOTS.get(owner.asLong());
        if (snapshot != null && snapshot.visualIdentity() == visualIdentity) {
            synchronized (TRACK_VISUAL_LIFECYCLE_LOCK) {
                trackVisualRetiredTransformed += snapshot.transformed();
            }
            TRACK_VISUAL_SNAPSHOTS.remove(owner.asLong(), snapshot);
        }
    }

    public static TrackVisualLifecycle trackVisualLifecycle() {
        synchronized (TRACK_VISUAL_LIFECYCLE_LOCK) {
            int instances = TRACK_VISUAL_SNAPSHOTS.values().stream()
                    .mapToInt(TrackVisualSnapshot::instances).sum();
            long transformed = TRACK_VISUAL_SNAPSHOTS.values().stream()
                    .mapToLong(TrackVisualSnapshot::transformed).sum()
                    + trackVisualRetiredTransformed;
            return new TrackVisualLifecycle(TRACK_VISUAL_SNAPSHOTS.size(),
                    trackInstanceCreated, trackInstanceDeleted, instances,
                    trackVisualPeakInstances, transformed);
        }
    }

    public static FrameStats trackVisualFrameStats(BlockPos owner) {
        FrameTiming timing = TRACK_VISUAL_TIMINGS.get(owner.asLong());
        return timing == null ? new FrameStats(0, 0, 0, 0, 0) : timing.stats();
    }

    public static void reset() {
        CURRENT_OFF_FRAME.remove();
        ACTIVE_FRAMES.set(0);
        OFF_SNAPSHOTS.clear();
        OFF_VERTICES.clear();
        TRACK_VISUAL_SNAPSHOTS.clear();
        TRACK_VISUAL_TIMINGS.clear();
        synchronized (TRACK_VISUAL_LIFECYCLE_LOCK) {
            trackInstanceCreated = 0;
            trackInstanceDeleted = 0;
            trackInstanceActive = 0;
            trackVisualRetiredTransformed = 0;
            trackVisualPeakInstances = 0;
        }
    }

    private static String uniform3(Uniform uniform) {
        if (uniform == null) return "missing";
        FloatBuffer values = uniform.getFloatBuffer();
        if (values == null || values.capacity() < 3) return "unavailable";
        return String.format(Locale.ROOT, "%.5f/%.5f/%.5f",
                values.get(0), values.get(1), values.get(2));
    }

    private static String matrix(Matrix4f matrix) {
        float[] values = new float[16];
        matrix.get(values);
        return String.format(Locale.ROOT,
                "[%.5f,%.5f,%.5f,%.5f|%.5f,%.5f,%.5f,%.5f|"
                        + "%.5f,%.5f,%.5f,%.5f|%.5f,%.5f,%.5f,%.5f]",
                values[0], values[1], values[2], values[3],
                values[4], values[5], values[6], values[7],
                values[8], values[9], values[10], values[11],
                values[12], values[13], values[14], values[15]);
    }

    private static String vector(Vec3 vector) {
        return vector == null ? "none" : String.format(Locale.ROOT, "%.5f/%.5f/%.5f",
                vector.x, vector.y, vector.z);
    }

    private static final class OffFrame {
        private final BlockPos owner;
        private final int ownerIdentity;
        private final int connectionCount;
        private final Matrix4f renderPose;
        private boolean supportsVisualization;
        private int sinkAcquisitions;
        private int connectionIterations;
        private int primaryConnections;
        private int segmentCount;
        private int sbbCalls;
        private int vertices;
        private String sourceLayer = "none";
        private String mappedLayer = "none";
        private boolean entitySpace;
        private String shaderName = "none";
        private boolean ringWorldLayout;
        private String chunkOffset = "unobserved";
        private Matrix4f bezierPose;
        private Matrix4f originalPose;
        private Matrix4f intrinsicPose;
        private Vec3 camera;
        private Vec3 curveFirst;
        private Vec3 curveMiddle;
        private Vec3 curveLast;
        private Vector3f firstVertex;
        private Vector3f middleVertex;
        private Vector3f lastVertex;
        private final List<Vec3> emittedVertices = new ArrayList<>();

        private OffFrame(BlockPos owner, int ownerIdentity, int connectionCount, Matrix4f renderPose) {
            this.owner = owner.immutable();
            this.ownerIdentity = ownerIdentity;
            this.connectionCount = connectionCount;
            this.renderPose = renderPose;
        }

        private void vertex(float x, float y, float z) {
            vertices++;
            Vector3f value = new Vector3f(x, y, z);
            emittedVertices.add(new Vec3(x, y, z));
            if (firstVertex == null) firstVertex = value;
            if ((vertices & 31) == 0) middleVertex = value;
            lastVertex = value;
        }

        private OffSnapshot snapshot() {
            return new OffSnapshot(owner, ownerIdentity, connectionCount,
                    supportsVisualization, sinkAcquisitions, connectionIterations,
                    primaryConnections, segmentCount, sbbCalls, vertices,
                    sourceLayer, mappedLayer, entitySpace,
                    shaderName, ringWorldLayout, chunkOffset, matrix(renderPose),
                    originalPose == null ? "none" : matrix(originalPose),
                    intrinsicPose == null ? "none" : matrix(intrinsicPose),
                    vector(camera),
                    bezierPose == null ? "none" : matrix(bezierPose),
                    vector(curveFirst), vector(curveMiddle), vector(curveLast),
                    vertex(firstVertex), vertex(middleVertex), vertex(lastVertex));
        }

        private static String vertex(Vector3f value) {
            return value == null ? "none" : String.format(Locale.ROOT, "%.5f/%.5f/%.5f",
                    value.x, value.y, value.z);
        }
    }

    private static final class CountingVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final OffFrame frame;

        private CountingVertexConsumer(VertexConsumer delegate, OffFrame frame) {
            this.delegate = delegate;
            this.frame = frame;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            frame.vertex(x, y, z);
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }

    public record OffSnapshot(
            BlockPos owner, int ownerIdentity, int connectionCount,
            boolean supportsVisualization, int sinkAcquisitions,
            int connectionIterations, int primaryConnections, int segmentCount,
            int sbbCalls, int vertices, String sourceLayer, String mappedLayer,
            boolean entitySpace, String shaderName,
            boolean ringWorldLayout, String chunkOffset, String renderPose,
            String originalPose, String intrinsicPose, String camera,
            String bezierPose, String curveFirst, String curveMiddle, String curveLast,
            String firstVertex, String middleVertex, String lastVertex) { }

    public record TrackVisualSnapshot(
            BlockPos owner, int visualIdentity, int instances, int transformed,
            long captures, long frames) { }

    public record TrackVisualLifecycle(
            int active, long created, long deleted, int instances,
            int peakInstances, long transformed) { }

    public record FrameStats(
            int samples, double p50Ms, double p95Ms, double p99Ms, int over50Ms) { }

    private static final class FrameTiming {
        private final long[] intervals = new long[2048];
        private long previous;
        private int count;

        synchronized void record(long now) {
            if (previous != 0L) {
                intervals[count % intervals.length] = now - previous;
                count++;
            }
            previous = now;
        }

        synchronized FrameStats stats() {
            int size = Math.min(count, intervals.length);
            if (size == 0) return new FrameStats(0, 0, 0, 0, 0);
            long[] sorted = new long[size];
            int start = Math.max(0, count - size);
            for (int index = 0; index < size; index++)
                sorted[index] = intervals[(start + index) % intervals.length];
            Arrays.sort(sorted);
            int over50 = 0;
            for (long nanos : sorted) if (nanos > 50_000_000L) over50++;
            return new FrameStats(size, percentile(sorted, .50), percentile(sorted, .95),
                    percentile(sorted, .99), over50);
        }

        private static double percentile(long[] sorted, double fraction) {
            int index = (int) Math.ceil(sorted.length * fraction) - 1;
            return sorted[Math.max(0, Math.min(index, sorted.length - 1))] / 1_000_000.0;
        }
    }
}
