package dev.ringworld.platform.neoforge.compat.create610;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.BezierConnection.SegmentAngles;
import com.simibubi.create.content.trains.track.TrackMaterial.TrackModelHolder;
import com.simibubi.create.foundation.render.SpecialModels;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingObjectTransform;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Property-gated, fixture-only comparison of Create's native track handoff
 * vertices with RingWorld's exact per-vertex and current owner-rigid images.
 */
final class RingCreate610TrackJointDiagnostics {
    private static final double RAIL_OFFSET = .965;

    private RingCreate610TrackJointDiagnostics() { }

    static Evidence observe(
            Minecraft client, BlockPos primaryOwner, RingGeometry geometry, Vec3 camera,
            float yaw, float pitch, int width, int height) {
        if (!RingCreate610TrackRenderDiagnostics.enabled()) return null;
        Object track = client.level.getBlockEntity(primaryOwner);
        if (track == null || !track.getClass().getName().equals(
                "com.simibubi.create.content.trains.track.TrackBlockEntity"))
            throw new IllegalStateException("primary TrackBlockEntity is unavailable for joint audit");
        BezierConnection primary = primaryConnection(track);
        Joint primaryStart = joint(client, "primary-start", primary, true, geometry, camera,
                yaw, pitch, width, height, primaryOwner);
        Joint primaryEnd = joint(client, "primary-end", primary, false, geometry, camera,
                yaw, pitch, width, height, primaryOwner);
        BezierConnection secondary = primary.secondary();
        // Create stores both directed connections but renders only the primary
        // mesh. Bind the reverse-direction identities to those same two
        // physical handoffs instead of inventing a second rendered owner.
        Joint secondaryStart = reverseDirection(
                "secondary-start", secondary, true, primaryEnd);
        Joint secondaryEnd = reverseDirection(
                "secondary-end", secondary, false, primaryStart);
        List<Joint> joints = List.of(
                primaryStart, primaryEnd, secondaryStart, secondaryEnd);
        return new Evidence(
                joints.size(),
                joints.stream().mapToDouble(Joint::currentPhysicalGap).max().orElseThrow(),
                joints.stream().mapToDouble(Joint::rigidResidual).max().orElseThrow(),
                joints.stream().mapToDouble(Joint::currentPixelGap).max().orElseThrow(),
                joints.stream().mapToDouble(Joint::rigidPixelResidual).max().orElseThrow(),
                joints.stream().mapToDouble(Joint::intrinsicGap).max().orElseThrow(),
                joints.stream().mapToDouble(Joint::segmentRigidResidual).max().orElseThrow(),
                joints.stream().mapToDouble(Joint::segmentPhysicalGap).max().orElseThrow(),
                joints);
    }

    static void log(String capture, Evidence evidence) {
        RingWorldMod.LOGGER.info(
                "[create-train-track-joints] capture={} jointCount={} "
                        + "worstJointCurrentPhysicalGap={} worstJointRigidResidual={} "
                        + "worstJointCurrentPixelGap={} worstJointRigidPixelResidual={} "
                        + "worstJointIntrinsicGap={} worstSegmentRigidResidual={} "
                        + "worstSegmentPhysicalGap={} graphicalStatus=CANDIDATE_PENDING_PIXEL_ORACLE",
                capture, evidence.jointCount(), evidence.worstJointCurrentPhysicalGap(),
                evidence.worstJointRigidResidual(), evidence.worstJointCurrentPixelGap(),
                evidence.worstJointRigidPixelResidual(), evidence.worstJointIntrinsicGap(),
                evidence.worstSegmentRigidResidual(), evidence.worstSegmentPhysicalGap());
        for (Joint joint : evidence.joints()) {
            for (Rail rail : joint.rails()) {
                RingWorldMod.LOGGER.info(
                        "[create-train-track-joint] capture={} jointCount={} joint={} rail={} "
                                + "intrinsicGap={} exactPhysicalGap={} rigidResidual={} "
                                + "currentPhysicalGap={} rigidPixelResidual={} currentPixelGap={} "
                                + "segmentRigidResidual={} segmentPhysicalGap={} "
                        + "offEmittedToIntrinsic={} offEmittedToExact={} "
                                + "exactCurve={} exactStraight={} currentCurve={}",
                        capture, evidence.jointCount(), joint.id(), rail.side(),
                        rail.intrinsicGap(), rail.exactPhysicalGap(), rail.rigidResidual(),
                        rail.currentPhysicalGap(), rail.rigidPixelResidual(),
                        rail.currentPixelGap(), rail.segmentRigidResidual(),
                        rail.segmentPhysicalGap(), rail.offEmittedToIntrinsic(),
                        rail.offEmittedToExact(), screenValue(rail.exactCurveScreen()),
                        screenValue(rail.exactStraightScreen()),
                        screenValue(rail.currentCurveScreen()));
            }
        }
    }

    private static Joint joint(
            Minecraft client, String id, BezierConnection connection, boolean start,
            RingGeometry geometry, Vec3 camera, float yaw, float pitch, int width, int height,
            BlockPos renderOwner) {
        int sideIndex = start ? 0 : 1;
        List<BlockPos> owners = owners(connection);
        BlockPos owner = owners.getFirst();
        BlockPos adjacentOwner = owners.get(sideIndex);
        double t = start ? 0.0 : 1.0;
        Vec3 center = connection.getPosition(t);
        Vec3 normal = connection.getNormal(t);
        Vec3 axis = coupleVec3(connection, "axes", sideIndex).normalize();
        Vec3 lateral = axis.cross(normal).normalize();
        if (!finite(axis) || !finite(lateral) || lateral.lengthSqr() < 0.99)
            throw new IllegalStateException("Create curve has no finite rail basis at " + id);
        List<Vec3> straight = straightVertices(client, adjacentOwner);
        SegmentAngles segments = connection.getBakedSegments();
        int segmentIndex = start ? 1 : segments.length - 1;
        TrackModelHolder models = connection.getMaterial().getModelHolder();
        List<Rail> rails = new ArrayList<>();
        for (boolean left : List.of(true, false)) {
            Vec3 target = center.add(lateral.scale(left ? RAIL_OFFSET : -RAIL_OFFSET));
            Pose transform = railTransform(segments, segmentIndex, left);
            Model model = SpecialModels.flatChunk(
                    left ? models.leftSegment() : models.rightSegment());
            Vec3 curveVertex = nearest(
                    transformedVertices(model, transform.pose(), owner), target);
            Vec3 straightVertex = nearest(straight, curveVertex);
            Vec3 exactCurve = geometry.toCameraLocal(curveVertex, camera);
            Vec3 exactStraight = geometry.toCameraLocal(straightVertex, camera);
            // Exact Create emits only the primary copy. Secondary-direction
            // joints therefore bind to the same primary render owner, with
            // the connection's native vertex order reversed.
            Vec3 rigidCurve = ownerRigid(geometry, camera, renderOwner, curveVertex);
            Vector3f localAnchor = transform.pose().getTranslation(new Vector3f());
            Vec3 segmentAnchor = new Vec3(owner.getX() + localAnchor.x,
                    owner.getY() + localAnchor.y, owner.getZ() + localAnchor.z);
            Vec3 segmentCurve = pointRigid(
                    geometry, camera, segmentAnchor, curveVertex);
            boolean backendOff = "flywheel:off".equals(System.getProperty(
                    "ringworld.createCompatTrainCurveBackend"));
            Vec3 currentCurve = backendOff ? exactCurve : segmentCurve;
            Vec3 intrinsicCameraLocal = curveVertex.subtract(camera);
            Vec3 emittedOff = RingCreate610TrackRenderDiagnostics.nearestOffVertex(
                    renderOwner, intrinsicCameraLocal);
            Screen exactCurveScreen = screen(exactCurve, yaw, pitch, width, height);
            Screen exactStraightScreen = screen(exactStraight, yaw, pitch, width, height);
            Screen rigidCurveScreen = screen(rigidCurve, yaw, pitch, width, height);
            Screen currentCurveScreen = screen(currentCurve, yaw, pitch, width, height);
            rails.add(new Rail(
                    left ? "left" : "right", target, curveVertex, straightVertex,
                    curveVertex.distanceTo(straightVertex),
                    exactCurve.distanceTo(exactStraight),
                    rigidCurve.distanceTo(exactCurve),
                    currentCurve.distanceTo(exactStraight),
                    vector(rigidCurve.subtract(exactCurve)),
                    pixelVector(rigidCurveScreen, exactCurveScreen),
                    pixelDistance(rigidCurveScreen, exactCurveScreen),
                    pixelDistance(currentCurveScreen, exactStraightScreen),
                    segmentCurve.distanceTo(exactCurve),
                    segmentCurve.distanceTo(exactStraight),
                    emittedOff == null ? Double.NaN : emittedOff.distanceTo(intrinsicCameraLocal),
                    emittedOff == null ? Double.NaN : emittedOff.distanceTo(exactCurve),
                    exactCurveScreen, exactStraightScreen, currentCurveScreen));
        }

        Pose tieTransform = segments.tieTransform[segmentIndex];
        Vec3 tieVertex = nearest(
                transformedVertices(SpecialModels.flatChunk(models.tie()),
                        tieTransform.pose(), owner), center);
        Vec3 exactTie = geometry.toCameraLocal(tieVertex, camera);
        Vec3 rigidTie = ownerRigid(geometry, camera, renderOwner, tieVertex);
        Screen exactTieScreen = screen(exactTie, yaw, pitch, width, height);
        Screen rigidTieScreen = screen(rigidTie, yaw, pitch, width, height);

        return new Joint(
                id, owner, renderOwner, connection.getKey(), adjacentOwner,
                coupleVec3(connection, "starts", sideIndex),
                coupleVec3(connection, "axes", sideIndex), center, normal,
                rails.stream().mapToDouble(Rail::intrinsicGap).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::exactPhysicalGap).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::rigidResidual).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::currentPhysicalGap).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::rigidPixelResidual).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::currentPixelGap).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::segmentRigidResidual).max().orElseThrow(),
                rails.stream().mapToDouble(Rail::segmentPhysicalGap).max().orElseThrow(),
                tieVertex, rigidTie.distanceTo(exactTie),
                pixelDistance(rigidTieScreen, exactTieScreen), rails);
    }

    private static Joint reverseDirection(
            String id, BezierConnection directed, boolean start, Joint physical) {
        int sideIndex = start ? 0 : 1;
        List<BlockPos> directedOwners = owners(directed);
        List<Rail> reversedRails = physical.rails().stream()
                .map(rail -> new Rail(
                        rail.side().equals("left") ? "right" : "left",
                        rail.target(), rail.curveVertex(), rail.straightVertex(),
                        rail.intrinsicGap(), rail.exactPhysicalGap(), rail.rigidResidual(),
                        rail.currentPhysicalGap(), rail.rigidResidualVector(),
                        rail.rigidPixelResidualVector(), rail.rigidPixelResidual(),
                        rail.currentPixelGap(), rail.segmentRigidResidual(),
                        rail.segmentPhysicalGap(), rail.offEmittedToIntrinsic(),
                        rail.offEmittedToExact(), rail.exactCurveScreen(),
                        rail.exactStraightScreen(), rail.currentCurveScreen()))
                .toList();
        double t = start ? 0.0 : 1.0;
        return new Joint(
                id, directedOwners.getFirst(), physical.renderOwner(), directed.getKey(),
                directedOwners.get(sideIndex), coupleVec3(directed, "starts", sideIndex),
                coupleVec3(directed, "axes", sideIndex), directed.getPosition(t),
                directed.getNormal(t), physical.intrinsicGap(), physical.exactPhysicalGap(),
                physical.rigidResidual(), physical.currentPhysicalGap(),
                physical.rigidPixelResidual(), physical.currentPixelGap(),
                physical.segmentRigidResidual(), physical.segmentPhysicalGap(),
                physical.tieVertex(), physical.tieRigidResidual(),
                physical.tiePixelResidual(), reversedRails);
    }

    private static List<Vec3> transformedVertices(
            Model model, Matrix4f transform, BlockPos owner) {
        List<Vec3> result = new ArrayList<>();
        for (Model.ConfiguredMesh configured : model.meshes()) {
            Capture vertices = new Capture(configured.mesh().vertexCount());
            configured.mesh().write(vertices);
            for (int index = 0; index < vertices.vertexCount(); index++) {
                Vector3f value = new Vector3f(
                        vertices.x(index), vertices.y(index), vertices.z(index));
                transform.transformPosition(value);
                Vec3 world = new Vec3(owner.getX() + value.x,
                        owner.getY() + value.y, owner.getZ() + value.z);
                if (finite(world)) result.add(world);
            }
        }
        if (result.isEmpty()) throw new IllegalStateException("Create partial model has no vertices");
        return result;
    }

    private static BezierConnection primaryConnection(Object track) {
        try {
            Object raw = track.getClass().getMethod("getConnections").invoke(track);
            if (!(raw instanceof java.util.Map<?, ?> connections))
                throw new IllegalStateException("TrackBlockEntity connections are not a map");
            return connections.values().stream()
                    .filter(BezierConnection.class::isInstance)
                    .map(BezierConnection.class::cast)
                    .filter(BezierConnection::isPrimary)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "primary TrackBlockEntity has no primary curve for joint audit"));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact TrackBlockEntity diagnostics ABI drift", failure);
        }
    }

    private static List<BlockPos> owners(BezierConnection connection) {
        CompoundTag encoded = connection.write(BlockPos.ZERO);
        ListTag positions = encoded.getList("Positions", CompoundTag.TAG_COMPOUND);
        if (positions.size() != 2)
            throw new IllegalStateException("Create curve does not have exactly two owners");
        return List.of(
                NbtUtils.readBlockPos(positions.getCompound(0), "Pos")
                        .orElseThrow(() -> new IllegalStateException("first curve owner is missing")),
                NbtUtils.readBlockPos(positions.getCompound(1), "Pos")
                        .orElseThrow(() -> new IllegalStateException("second curve owner is missing")));
    }

    private static Pose railTransform(
            SegmentAngles segments, int segmentIndex, boolean left) {
        try {
            java.lang.reflect.Field field = SegmentAngles.class.getField("railTransforms");
            Object[] transforms = (Object[]) field.get(segments);
            return (Pose) transforms[segmentIndex].getClass()
                    .getMethod("get", boolean.class).invoke(transforms[segmentIndex], left);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact Create rail transform ABI drift", failure);
        }
    }

    private static Vec3 coupleVec3(
            BezierConnection connection, String fieldName, int index) {
        try {
            Object couple = BezierConnection.class.getField(fieldName).get(connection);
            return (Vec3) couple.getClass().getMethod(index == 0 ? "getFirst" : "getSecond")
                    .invoke(couple);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(
                    "exact Create " + fieldName + " diagnostics ABI drift", failure);
        }
    }

    private static List<Vec3> straightVertices(Minecraft client, BlockPos position) {
        BlockState state = client.level.getBlockState(position);
        BakedModel model = client.getBlockRenderer().getBlockModel(state);
        ModelData data = model.getModelData(client.level, position, state, ModelData.EMPTY);
        Set<RenderType> layers = new LinkedHashSet<>();
        model.getRenderTypes(state, RandomSource.create(0x52494e47L), data)
                .forEach(layers::add);
        if (layers.isEmpty()) layers.add(null);
        List<Vec3> result = new ArrayList<>();
        List<Direction> faces = new ArrayList<>();
        faces.add(null);
        faces.addAll(List.of(Direction.values()));
        int stride = DefaultVertexFormat.BLOCK.getVertexSize() / Integer.BYTES;
        for (RenderType layer : layers) {
            for (Direction face : faces) {
                List<BakedQuad> quads = model.getQuads(state, face,
                        RandomSource.create(0x52494e47L), data, layer);
                for (BakedQuad quad : quads) {
                    int[] encoded = quad.getVertices();
                    for (int offset = 0; offset + 2 < encoded.length; offset += stride) {
                        Vec3 vertex = new Vec3(
                                position.getX() + Float.intBitsToFloat(encoded[offset]),
                                position.getY() + Float.intBitsToFloat(encoded[offset + 1]),
                                position.getZ() + Float.intBitsToFloat(encoded[offset + 2]));
                        if (finite(vertex)) result.add(vertex);
                    }
                }
            }
        }
        if (result.isEmpty())
            throw new IllegalStateException("adjacent straight track baked model has no vertices at "
                    + position + " state=" + state);
        return result;
    }

    private static Vec3 ownerRigid(
            RingGeometry geometry, Vec3 camera, BlockPos owner, Vec3 intrinsic) {
        return pointRigid(geometry, camera, Vec3.atLowerCornerOf(owner), intrinsic);
    }

    private static Vec3 pointRigid(
            RingGeometry geometry, Vec3 camera, Vec3 anchor, Vec3 intrinsic) {
        RingObjectTransform root = RingObjectTransform.fromCameraRelative(
                geometry, camera, anchor.x - camera.x,
                anchor.y - camera.y, anchor.z - camera.z);
        Vec3 offset = intrinsic.subtract(anchor);
        double sine = Math.sin(root.tangentAngleRadians());
        double cosine = Math.cos(root.tangentAngleRadians());
        return root.cameraLocalPosition().add(
                offset.x * cosine - offset.y * sine,
                offset.x * sine + offset.y * cosine,
                offset.z);
    }

    private static Screen screen(
            Vec3 local, float yaw, float pitch, int width, int height) {
        RingCreate610FixtureProjection.Projection projection =
                RingCreate610FixtureProjection.projectCameraLocal(
                        List.of(local), local, yaw, pitch, width, height, 70.0);
        return new Screen(projection.centerX(), projection.centerY(), projection.centerDepth());
    }

    private static Vec3 nearest(List<Vec3> values, Vec3 target) {
        Vec3 nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Vec3 value : values) {
            double candidate = value.distanceToSqr(target);
            if (candidate < distance) {
                distance = candidate;
                nearest = value;
            }
        }
        if (nearest == null) throw new IllegalStateException("no finite track vertex");
        return nearest;
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private static double pixelDistance(Screen first, Screen second) {
        if (!first.finite() || !second.finite()) return Double.POSITIVE_INFINITY;
        return Math.hypot(first.x - second.x, first.y - second.y);
    }

    private static String pixelVector(Screen current, Screen expected) {
        if (!current.finite() || !expected.finite()) return "nonfinite";
        return String.format(Locale.ROOT, "%.4f/%.4f",
                current.x - expected.x, current.y - expected.y);
    }

    private static String vector(Vec3 value) {
        return String.format(Locale.ROOT, "%.6f/%.6f/%.6f", value.x, value.y, value.z);
    }

    private static String screenValue(Screen value) {
        return String.format(Locale.ROOT, "%.4f/%.4f/%.6f", value.x, value.y, value.depth);
    }

    record Evidence(
            int jointCount, double worstJointCurrentPhysicalGap,
            double worstJointRigidResidual, double worstJointCurrentPixelGap,
            double worstJointRigidPixelResidual, double worstJointIntrinsicGap,
            double worstSegmentRigidResidual, double worstSegmentPhysicalGap,
            List<Joint> joints) {
        boolean allJointScreensInViewport(int width, int height) {
            return joints.stream().flatMap(joint -> joint.rails().stream()).allMatch(rail ->
                    rail.exactCurveScreen().inViewport(width, height)
                            && rail.exactStraightScreen().inViewport(width, height)
                            && rail.currentCurveScreen().inViewport(width, height));
        }
    }

    record Joint(
            String id, BlockPos owner, BlockPos renderOwner,
            BlockPos key, BlockPos adjacentOwner,
            Vec3 nativeStart, Vec3 nativeAxis, Vec3 curveCenter, Vec3 curveNormal,
            double intrinsicGap, double exactPhysicalGap, double rigidResidual,
            double currentPhysicalGap, double rigidPixelResidual, double currentPixelGap,
            double segmentRigidResidual, double segmentPhysicalGap,
            Vec3 tieVertex, double tieRigidResidual, double tiePixelResidual,
            List<Rail> rails) { }

    record Rail(
            String side, Vec3 target, Vec3 curveVertex, Vec3 straightVertex,
            double intrinsicGap, double exactPhysicalGap, double rigidResidual,
            double currentPhysicalGap, String rigidResidualVector,
            String rigidPixelResidualVector, double rigidPixelResidual,
            double currentPixelGap, double segmentRigidResidual,
            double segmentPhysicalGap, double offEmittedToIntrinsic,
            double offEmittedToExact, Screen exactCurveScreen,
            Screen exactStraightScreen, Screen currentCurveScreen) { }

    record Screen(double x, double y, double depth) {
        boolean finite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(depth)
                    && depth > 0.0;
        }


        boolean inViewport(int width, int height) {
            return finite() && x >= 0.0 && x < width && y >= 0.0 && y < height;
        }
    }

    private static final class Capture implements MutableVertexList {
        private final float[] x;
        private final float[] y;
        private final float[] z;

        private Capture(int size) {
            x = new float[size];
            y = new float[size];
            z = new float[size];
        }

        @Override public int vertexCount() { return x.length; }
        @Override public float x(int index) { return x[index]; }
        @Override public float y(int index) { return y[index]; }
        @Override public float z(int index) { return z[index]; }
        @Override public void x(int index, float value) { x[index] = value; }
        @Override public void y(int index, float value) { y[index] = value; }
        @Override public void z(int index, float value) { z[index] = value; }
        @Override public float r(int index) { return 1.0f; }
        @Override public float g(int index) { return 1.0f; }
        @Override public float b(int index) { return 1.0f; }
        @Override public float a(int index) { return 1.0f; }
        @Override public float u(int index) { return 0.0f; }
        @Override public float v(int index) { return 0.0f; }
        @Override public int overlay(int index) { return 0; }
        @Override public int light(int index) { return 0; }
        @Override public float normalX(int index) { return 0.0f; }
        @Override public float normalY(int index) { return 1.0f; }
        @Override public float normalZ(int index) { return 0.0f; }
        @Override public void r(int index, float value) { }
        @Override public void g(int index, float value) { }
        @Override public void b(int index, float value) { }
        @Override public void a(int index, float value) { }
        @Override public void u(int index, float value) { }
        @Override public void v(int index, float value) { }
        @Override public void overlay(int index, int value) { }
        @Override public void light(int index, int value) { }
        @Override public void normalX(int index, float value) { }
        @Override public void normalY(int index, float value) { }
        @Override public void normalZ(int index, float value) { }
    }
}
