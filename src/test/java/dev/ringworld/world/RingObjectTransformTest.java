package dev.ringworld.world;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class RingObjectTransformTest {
    private static final double EPSILON = 1.0e-9;

    @Test
    void movingAttachmentTracksItsOwnTangentAcrossEitherSeamImage() {
        RingGeometry geometry = new RingGeometry(416, 2048);
        for (int sign : new int[]{-1, 1}) {
            Vec3 eye = new Vec3(2048, 147, 3);
            RingObjectTransform parent = RingObjectTransform.fromCameraRelative(
                    geometry, eye, -5 * sign, -3, -3);
            for (double t : new double[]{0, 0.125, 4.99, 5, 5.01, 9.875, 10}) {
                RingObjectTransform target = RingObjectTransform.fromCameraRelative(
                        geometry, eye, sign * (t - 5) - 2048, -2.0625, -2.5);
                RingObjectTransform child = target.rigidRelativeTo(parent);
                assertEquals(1.0, child.tangentScale(), EPSILON);
                assertEquals(target.tangentAngleRadians(),
                        (float) parent.tangentAngleRadians() + child.tangentAngleRadians(), EPSILON);
                Vec3 position = parent.rigidAttachment(geometry, Vec3.ZERO, child.cameraLocalPosition());
                assertEquals(0, target.cameraLocalPosition().distanceTo(position), EPSILON);
            }
        }
    }

    @Test
    void rigidAttachmentUsesOwnerFrameAcrossTheSeamWithoutScalingTheOffset() {
        RingGeometry geometry = new RingGeometry(416, 2048);
        Vec3 owner = new Vec3(4.5, 121, 72.5);
        Vec3 socket = new Vec3(2044.25, 121.5, 72);
        for (double cameraX : new double[]{-42, 0, 2040, 4096}) {
            Vec3 camera = new Vec3(cameraX, 123, 106);
            RingObjectTransform pose = RingObjectTransform.fromCameraRelative(
                    geometry, camera, owner.x - cameraX, -2, -33.5);
            Vec3 point = pose.rigidAttachment(geometry, owner, socket);
            assertVecEquals(point, pose.rigidAttachment(geometry, owner, socket.add(-2048, 0, 0)));
            assertEquals(new Vec3(-8.25, .5, -.5).length(),
                    point.distanceTo(pose.cameraLocalPosition()), EPSILON);
            assertVecEquals(pose.rigidBounds(new AABB(-8.25, .5, -.5, -8.25, .5, -.5)).getCenter(), point);
        }
    }

    @Test
    void oppositeEndsOfALinkFollowIndependentOwnerRotations() {
        RingGeometry geometry = new RingGeometry(416, 2048);
        Vec3 camera = new Vec3(0, 122, 72);
        for (int sign : new int[]{-1, 1}) {
            Vec3 owner = new Vec3(7 * sign, 122, 72);
            RingObjectTransform pose = RingObjectTransform.fromCameraRelative(
                    geometry, camera, owner.x, 0, 0);
            Vec3 point = pose.rigidAttachment(geometry, owner, new Vec3(sign, 122, 72));
            double angle = (float)(7 * 2 * Math.PI / 2048);
            assertVecEquals(pose.cameraLocalPosition().add(
                    -6 * sign * Math.cos(angle), -6 * Math.sin(angle), 0), point);
        }
    }

    @Test
    void embedsAnchorAndTangentFrameFromTheSameIntrinsicPoint() {
        RingGeometry geometry = new RingGeometry(256, 2_048);
        Vec3 camera = new Vec3(12.25, 80.0, -3.5);
        Vec3 relative = new Vec3(73.5, 4.25, 9.0);

        RingObjectTransform transform = RingObjectTransform.fromCameraRelative(
                geometry, camera, relative.x, relative.y, relative.z);
        Vec3 anchor = camera.add(relative);

        assertVecEquals(geometry.toCameraLocal(anchor, camera), transform.cameraLocalPosition());
        assertEquals(
                geometry.tangentFrameAngle(camera.x, anchor.x),
                transform.tangentAngleRadians(), EPSILON);
    }

    @Test
    void choosesTheContinuousTangentFrameAcrossTheSeam() {
        RingGeometry geometry = new RingGeometry(256, 2_048);
        Vec3 camera = new Vec3(2_047.75, 64.0, 0.0);

        RingObjectTransform transform = RingObjectTransform.fromCameraRelative(
                geometry, camera, 0.5, 0.0, 0.0);

        assertEquals(Math.PI * 2.0 * 0.5 / 2_048.0,
                transform.tangentAngleRadians(), EPSILON);
        assertVecEquals(
                geometry.toCameraLocal(new Vec3(2_048.25, 64.0, 0.0), camera),
                transform.cameraLocalPosition());
    }

    @Test
    void rigidCullingBoxEnclosesEachCornerOfAnOffCenterModelAtTheSeam() {
        RingGeometry geometry = new RingGeometry(256, 2_048);
        Vec3 camera = new Vec3(2_018.5, 115.0, -30.0);
        AABB model = new AABB(-48, -3, 5, -12, 24, 17);
        for (double dx : new double[]{96.0, 96.0 - 2_048.0, -677.0}) {
            RingObjectTransform pose = RingObjectTransform.fromCameraRelative(geometry, camera, dx, -4, 17);
            AABB actual = pose.rigidBounds(model);
            double angle = (float)pose.tangentAngleRadians();
            AABB expected = null;
            for (double x : new double[]{model.minX, model.maxX})
                for (double y : new double[]{model.minY, model.maxY})
                    for (double z : new double[]{model.minZ, model.maxZ}) {
                        Vec3 corner = pose.cameraLocalPosition().add(
                                x * Math.cos(angle) - y * Math.sin(angle),
                                x * Math.sin(angle) + y * Math.cos(angle), z);
                        AABB point = new AABB(corner, corner);
                        expected = expected == null ? point : expected.minmax(point);
                    }
            assertVecEquals(expected.getCenter(), actual.getCenter());
            assertEquals(expected.getXsize(), actual.getXsize(), EPSILON);
            assertEquals(expected.getYsize(), actual.getYsize(), EPSILON);
            assertEquals(expected.getZsize(), actual.getZsize(), EPSILON);
        }
    }

    @Test
    void tangentScaleMatchesCurvedTerrainAtDepthAndAboveSurface() {
        for (int circumference : new int[]{2_048, 16_384}) {
            RingGeometry geometry = new RingGeometry(256, circumference);
            Vec3 camera = new Vec3(12.25, 80.0, 0.0);
            for (double anchorY : new double[]{-60.0, 64.0, 100.0}) {
                double relativeX = 73.5;
                RingObjectTransform pose = RingObjectTransform.fromCameraRelative(
                        geometry, camera, relativeX, anchorY - camera.y, 0.0);
                assertEquals(geometry.physicalRadiusAt(anchorY) / geometry.radius(),
                        pose.tangentScale(), EPSILON);

                double step = 1.0e-4;
                Vec3 anchor = camera.add(relativeX, anchorY - camera.y, 0.0);
                Vec3 before = geometry.toCameraLocal(anchor.add(-step, 0.0, 0.0), camera);
                Vec3 after = geometry.toCameraLocal(anchor.add(step, 0.0, 0.0), camera);
                assertEquals(pose.tangentScale() * Math.cos(pose.tangentAngleRadians()),
                        (after.x - before.x) / (2.0 * step), 1.0e-6);
                assertEquals(pose.tangentScale() * Math.sin(pose.tangentAngleRadians()),
                        (after.y - before.y) / (2.0 * step), 1.0e-6);
            }
        }
    }

    private static void assertVecEquals(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x, actual.x, EPSILON);
        assertEquals(expected.y, actual.y, EPSILON);
        assertEquals(expected.z, actual.z, EPSILON);
    }
}
