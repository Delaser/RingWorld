package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.engine_room.flywheel.api.instance.InstancerProvider;
import dev.engine_room.flywheel.api.visualization.VisualEmbedding;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.junit.jupiter.api.Test;

class RingCreate610KineticEmbeddingTransformStateTest {
    @Test
    void createBeforeGeometryRetainsIdentityThenTransitionsToCurved() {
        RingCreate610KineticEmbeddingTransformState state =
                new RingCreate610KineticEmbeddingTransformState();
        Matrix4f poseIdentity = state.pose();
        BlockPos anchor = new BlockPos(2050, 124, 12);
        Vec3 camera = new Vec3(2053.75, 121.75, 9.5);
        Vec3i origin = new Vec3i(2048, 112, 0);

        assertEquals(RingCreate610KineticEmbeddingTransformState.Result.IDENTITY,
                state.update(anchor, camera, origin, null));
        assertSame(poseIdentity, state.pose());
        assertFalse(state.curved());
        assertTrue(identity(state.pose()));

        assertEquals(RingCreate610KineticEmbeddingTransformState.Result.CURVED,
                state.update(anchor, camera, origin, new RingGeometry(128, 2048)));
        assertSame(poseIdentity, state.pose());
        assertTrue(state.curved());
        assertFalse(identity(state.pose()));
    }

    @Test
    void invalidLiveGeometryInputNeverRetainsPreviousCurvature() {
        RingCreate610KineticEmbeddingTransformState state =
                new RingCreate610KineticEmbeddingTransformState();
        RingGeometry geometry = new RingGeometry(128, 2048);
        BlockPos anchor = new BlockPos(2050, 124, 12);
        Vec3i origin = new Vec3i(2048, 112, 0);
        assertEquals(RingCreate610KineticEmbeddingTransformState.Result.CURVED,
                state.update(anchor, new Vec3(2053.75, 121.75, 9.5), origin, geometry));
        assertEquals(RingCreate610KineticEmbeddingTransformState.Result.MALFORMED,
                state.update(anchor, new Vec3(Double.NaN, 121.75, 9.5), origin, geometry));
        assertFalse(state.curved());
        assertTrue(identity(state.pose()));
    }

    @Test
    void stationaryOwnerSkipsUploadUntilAnInputChangesOrTheVisualIsRecreated() {
        var embedding = new RecordingEmbedding();
        var owner = new RingCreate610KineticEmbeddingOwner();
        Object key = new Object();
        var anchor = new BlockPos.MutableBlockPos(512, 120, 100);
        Vec3 camera = new Vec3(464, 121, 72);
        RingGeometry geometry = new RingGeometry(416, 2048);
        owner.register(key, null, owner.createIdentityEmbedding(embedding));
        owner.updateForTest(key, anchor, camera, Vec3i.ZERO, geometry);
        owner.updateForTest(key, anchor, camera, Vec3i.ZERO, geometry);
        assertEquals(2, embedding.uploads);

        anchor.move(1, 0, 0);
        owner.updateForTest(key, anchor, camera, Vec3i.ZERO, geometry);
        camera = camera.add(1, 0, 0);
        owner.updateForTest(key, anchor, camera, Vec3i.ZERO, geometry);
        owner.updateForTest(key, anchor, camera, Vec3i.ZERO, null);
        assertEquals(5, embedding.uploads);
        owner.release(key);
        assertEquals(1, embedding.deletes);
        owner.register(key, null, owner.createIdentityEmbedding(embedding));
        owner.updateForTest(key, anchor, camera, Vec3i.ZERO, null);
        assertEquals(7, embedding.uploads);
    }

    private static final class RecordingEmbedding implements VisualEmbedding {
        int uploads;
        int deletes;

        public InstancerProvider instancerProvider() { throw new UnsupportedOperationException(); }
        public Vec3i renderOrigin() { return Vec3i.ZERO; }
        public VisualEmbedding createEmbedding(Vec3i origin) { return this; }
        public void transforms(Matrix4fc pose, Matrix3fc normal) { uploads++; }
        public void delete() { deletes++; }
    }

    private static boolean identity(Matrix4f matrix) {
        float[] actual = matrix.get(new float[16]);
        float[] expected = new Matrix4f().get(new float[16]);
        for (int index = 0; index < actual.length; index++) {
            if (Math.abs(actual[index] - expected[index]) > 1.0e-6F) return false;
        }
        return true;
    }

}
