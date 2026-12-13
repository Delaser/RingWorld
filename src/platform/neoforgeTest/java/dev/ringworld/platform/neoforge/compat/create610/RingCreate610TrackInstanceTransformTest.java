package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingNearbyProjection;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingObjectTransform;
import java.util.List;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

final class RingCreate610TrackInstanceTransformTest {
    @Test
    void preservesRotatedScaledNativePoseInBothPresentationCharts() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        Vec3i origin = new Vec3i(2032, 96, -32);
        Matrix4f nativePose = new Matrix4f()
                .translate(17.25F, 24.5F, 9.75F)
                .rotateY(0.37F)
                .rotateX(-0.19F)
                .scale(1.25F, 0.8F, 1.1F);
        Vector4f local = new Vector4f(0.42F, 0.17F, -0.31F, 1F);

        boolean previous = RingDistortionTuning.enabled();
        try {
            for (boolean corrected : new boolean[]{false, true}) {
                RingDistortionTuning.select(corrected);
                assertComposition(geometry, origin, new Vec3(2045.25, 117.5, -18.0), nativePose, local);
                assertComposition(geometry, origin, new Vec3(-2.75, 117.5, -18.0), nativePose, local);
            }
        } finally {
            RingDistortionTuning.select(previous);
        }
    }

    @Test
    void approachSegmentsStayOnTheToroidalDeckAcrossBothChartBoundaries() {
        RingGeometry ring = new RingGeometry(3328, 2048, true);
        Vec3i origin = new Vec3i(2032, 128, 3312);
        for (int direction : new int[]{-1, 1}) {
            Vec3 camera = new Vec3(7, 161, -42 * direction);
            for (int side : new int[]{-1, 1}) {
                double x = side * 42.5;
                double z = side * direction * 32.5;
                Matrix4f input = new Matrix4f().translate((float) (ring.wrapX(x) - origin.getX()),
                        20, (float) (ring.wrapZ(z) - origin.getZ())).rotateY(0.45f);
                Matrix4f out = new Matrix4f();
                assertTrue(RingCreate610TrackInstanceTransform.setCurved(out, input, origin, camera, ring));
                // Compare in world coordinates with the same segment authored on the camera's chart.
                Vec3 lift = RingDistortionTuning.object(ring, camera,
                        x - camera.x, 148 - camera.y, z - camera.z).cameraLocalPosition();
                assertEquals(x, out.m30() + origin.getX(), 0.001);
                assertEquals(camera.y + lift.y, out.m31() + origin.getY(), 0.001);
                assertEquals(z, out.m32() + origin.getZ(), 0.001);
                assertEquals(1, out.determinant(), 0.0001);
            }
        }
    }

    @Test
    void cameraAndRenderOriginAreIndependentAndInvalidNeverOverwritesOutput() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        Matrix4f nativePose = new Matrix4f().translate(33, 12, -7).rotateZ(.2F);
        Matrix4f output = new Matrix4f().translate(9, 8, 7);
        assertTrue(RingCreate610TrackInstanceTransform.setCurved(
                output, nativePose, new Vec3i(2000, 96, 32),
                new Vec3(2041.5, 111.25, 27.75), geometry));
        assertFalse(RingCreate610TrackInstanceTransform.setCurved(
                output, new Matrix4f(nativePose).m30(Float.NaN),
                new Vec3i(2000, 96, 32), new Vec3(2041.5, 111.25, 27.75), geometry));
    }

    @Test
    void poseTableUsesJavaIdentityRestoresBeforeRecaptureAndDropsStaleGeneration() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        Fake first = new Fake(new Matrix4f().translate(20, 5, 3));
        Fake equalButDistinct = new Fake(new Matrix4f().translate(20, 5, 3));
        RingCreate610TrackVisualPoseTable<Fake> table = new RingCreate610TrackVisualPoseTable<>();
        RingCreate610TrackVisualPoseTable.Access<Fake> access = new RingCreate610TrackVisualPoseTable.Access<>() {
            @Override public Matrix4fc pose(Fake instance) { return instance.pose; }
            @Override public void apply(Fake instance, Matrix4fc pose) {
                instance.pose.set(pose);
                instance.applies++;
            }
        };

        table.capture(consumer -> List.of(first, equalButDistinct).forEach(consumer), access);
        assertEquals(2, table.size());
        assertEquals(2, table.curve(access, new Vec3i(2000, 96, 0),
                new Vec3(2040, 100, 0), geometry));
        table.restoreNative(access);
        assertEquals(20, first.pose.m30(), 1e-5);

        Fake replacement = new Fake(new Matrix4f().translate(21, 5, 3));
        int staleApplyCount = first.applies;
        table.capture(consumer -> consumer.accept(replacement), access);
        table.restoreNative(access);
        assertEquals(staleApplyCount, first.applies);
        assertEquals(1, table.size());
        assertEquals(2, table.captures());
    }

    @Test
    void staleOwnerRestoreReturnsEveryInstanceToNativeThenDropsAllIdentities() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        Fake first = new Fake(new Matrix4f().translate(20, 5, 3));
        Fake second = new Fake(new Matrix4f().translate(24, 6, 4));
        RingCreate610TrackVisualPoseTable<Fake> table = new RingCreate610TrackVisualPoseTable<>();
        RingCreate610TrackVisualPoseTable.Access<Fake> access = access();
        table.capture(consumer -> List.of(first, second).forEach(consumer), access);
        assertEquals(2, table.curve(access, new Vec3i(2000, 96, 0),
                new Vec3(2040, 100, 0), geometry));
        table.restoreNativeAndClear(access);
        assertEquals(20, first.pose.m30(), 1e-5);
        assertEquals(24, second.pose.m30(), 1e-5);
        assertEquals(0, table.size());
        int firstApplies = first.applies;
        int secondApplies = second.applies;
        assertEquals(0, table.curve(access, new Vec3i(2000, 96, 0),
                new Vec3(2040, 100, 0), geometry));
        assertEquals(firstApplies, first.applies);
        assertEquals(secondApplies, second.applies);
    }

    @Test
    void updateAndDeleteFailuresRestoreNativeThenDropAllIdentityReferences() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        RingCreate610TrackVisualPoseTable.Access<Fake> access = access();

        Fake updateInstance = new Fake(new Matrix4f().translate(20, 5, 3));
        RingCreate610TrackVisualPoseTable<Fake> updateTable =
                new RingCreate610TrackVisualPoseTable<>();
        updateTable.capture(consumer -> consumer.accept(updateInstance), access);
        updateTable.curve(access, new Vec3i(2000, 96, 0),
                new Vec3(2040, 100, 0), geometry);
        RuntimeException updateFailure = new RuntimeException("native update failed");
        boolean[] updateSawNative = {false};
        RuntimeException observedUpdate = assertThrows(RuntimeException.class,
                () -> updateTable.updateNative(access, () -> {
                    updateSawNative[0] = Math.abs(updateInstance.pose.m30() - 20) < 1e-5;
                    updateInstance.pose.translate(3, 0, 0);
                    throw updateFailure;
                }, consumer -> consumer.accept(updateInstance), Fake.class));
        assertSame(updateFailure, observedUpdate);
        assertTrue(updateSawNative[0]);
        assertEquals(0, updateTable.size());

        Fake deleteInstance = new Fake(new Matrix4f().translate(24, 6, 4));
        RingCreate610TrackVisualPoseTable<Fake> deleteTable =
                new RingCreate610TrackVisualPoseTable<>();
        deleteTable.capture(consumer -> consumer.accept(deleteInstance), access);
        deleteTable.curve(access, new Vec3i(2000, 96, 0),
                new Vec3(2040, 100, 0), geometry);
        Error deleteFailure = new AssertionError("native delete failed");
        boolean[] deleteSawNative = {false};
        Error observedDelete = assertThrows(Error.class,
                () -> deleteTable.deleteNative(access, () -> {
                    deleteSawNative[0] = Math.abs(deleteInstance.pose.m30() - 24) < 1e-5;
                    throw deleteFailure;
                }));
        assertSame(deleteFailure, observedDelete);
        assertTrue(deleteSawNative[0]);
        assertEquals(0, deleteTable.size());
    }

    @Test
    void updateCountsReplacementGenerationAfterNativeNestedDelete() {
        RingCreate610TrackVisualPoseTable.Access<Fake> access = access();
        Fake oldInstance = new Fake(new Matrix4f().translate(20, 5, 3));
        Fake replacement = new Fake(new Matrix4f().translate(24, 6, 4));
        RingCreate610TrackVisualPoseTable<Fake> table = new RingCreate610TrackVisualPoseTable<>();
        table.capture(consumer -> consumer.accept(oldInstance), access);
        int priorAtCapture = table.updateNative(
                access,
                () -> assertEquals(1, table.deleteNative(access, () -> { })),
                consumer -> consumer.accept(replacement),
                Fake.class);
        assertEquals(0, priorAtCapture);
        assertEquals(1, table.size());
        table.restoreNative(access);
        assertEquals(24, replacement.pose.m30(), 1e-5);
    }

    @Test
    void captureRejectsWrongTypesAndDuplicateIdentitiesWithoutPartialReplacement() {
        Fake retained = new Fake(new Matrix4f().translate(20, 5, 3));
        RingCreate610TrackVisualPoseTable<Fake> table = new RingCreate610TrackVisualPoseTable<>();
        RingCreate610TrackVisualPoseTable.Access<Fake> access = access();
        table.capture(consumer -> consumer.accept(retained), access);

        IllegalStateException wrongType = assertThrows(IllegalStateException.class,
                () -> table.captureExact(consumer -> consumer.accept("not-an-instance"),
                        Fake.class, access));
        assertTrue(wrongType.getMessage().contains("unsupported instance type"));
        assertEquals(1, table.size());

        Fake duplicate = new Fake(new Matrix4f().translate(24, 6, 4));
        IllegalStateException repeated = assertThrows(IllegalStateException.class,
                () -> table.captureExact(consumer -> {
                    consumer.accept(duplicate);
                    consumer.accept(duplicate);
                }, Fake.class, access));
        assertTrue(repeated.getMessage().contains("same instance identity"));
        assertEquals(1, table.size());
        table.restoreNative(access);
        assertEquals(20, retained.pose.m30(), 1e-5);
    }

    @Test
    void malformedCurvatureRestoresNativeAndReportsIncompleteFrame() {
        Fake malformed = new Fake(new Matrix4f().translate(20, 5, 3).m30(Float.NaN));
        RingCreate610TrackVisualPoseTable<Fake> table = new RingCreate610TrackVisualPoseTable<>();
        RingCreate610TrackVisualPoseTable.Access<Fake> access = access();
        table.capture(consumer -> consumer.accept(malformed), access);
        assertEquals(0, table.curve(access, new Vec3i(2000, 96, 0),
                new Vec3(2040, 100, 0), new RingGeometry(128, 2048)));
        RingCreate610TrackVisualPoseTable.Snapshot snapshot = table.snapshot(access);
        assertEquals(1, snapshot.instances());
        assertEquals(0, snapshot.lastFrameTransformed());
        assertEquals(1, snapshot.lastFrameMalformed());
        assertEquals(1, snapshot.malformed());
        assertTrue(Float.isNaN(malformed.pose.m30()));
    }

    private static RingCreate610TrackVisualPoseTable.Access<Fake> access() {
        return new RingCreate610TrackVisualPoseTable.Access<>() {
            @Override public Matrix4fc pose(Fake instance) { return instance.pose; }
            @Override public void apply(Fake instance, Matrix4fc pose) {
                instance.pose.set(pose);
                instance.applies++;
            }
        };
    }

    private static void assertComposition(
            RingGeometry geometry, Vec3i origin, Vec3 camera,
            Matrix4f nativePose, Vector4f local) {
        Matrix4f curved = new Matrix4f();
        assertTrue(RingCreate610TrackInstanceTransform.setCurved(
                curved, nativePose, origin, camera, geometry));

        Vector4f nativeWorld = new Matrix4f(nativePose).transform(new Vector4f(local));
        double anchorX = origin.getX() + nativePose.m30();
        double anchorY = origin.getY() + nativePose.m31();
        double anchorZ = origin.getZ() + nativePose.m32();
        RingObjectTransform transform = RingDistortionTuning.enabled()
                ? RingNearbyProjection.create(geometry, camera.y, 320, RingDistortionTuning.chunks())
                    .object(camera, anchorX - camera.x, anchorY - camera.y, anchorZ - camera.z)
                : RingObjectTransform.fromCameraRelative(
                    geometry, camera, anchorX - camera.x, anchorY - camera.y, anchorZ - camera.z);
        double tangent = transform.tangentAngleRadians();
        double dx = nativeWorld.x - nativePose.m30();
        double dy = nativeWorld.y - nativePose.m31();
        double expectedX = transform.cameraLocalPosition().x + camera.x - origin.getX()
                + Math.cos(tangent) * dx - Math.sin(tangent) * dy;
        double expectedY = transform.cameraLocalPosition().y + camera.y - origin.getY()
                + Math.sin(tangent) * dx + Math.cos(tangent) * dy;
        double expectedZ = transform.cameraLocalPosition().z + camera.z - origin.getZ()
                + (nativeWorld.z - nativePose.m32());
        Vector4f actual = curved.transform(new Vector4f(local));
        assertEquals(expectedX, actual.x, 2e-4);
        assertEquals(expectedY, actual.y, 2e-4);
        assertEquals(expectedZ, actual.z, 2e-4);
    }

    private static final class Fake {
        private final Matrix4f pose;
        private int applies;
        private Fake(Matrix4f pose) { this.pose = pose; }
    }
}
