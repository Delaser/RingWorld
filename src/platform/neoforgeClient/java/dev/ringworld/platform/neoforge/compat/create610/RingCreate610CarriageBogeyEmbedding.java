package dev.ringworld.platform.neoforge.compat.create610;

import dev.engine_room.flywheel.api.visualization.VisualEmbedding;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Identity-owned curved parent for Create's root-context carriage bogey instances. */
public final class RingCreate610CarriageBogeyEmbedding {
    private final RingCreate610OwnedResource<VisualEmbedding> owned;
    private final Matrix4f pose = new Matrix4f();
    private final Matrix3f normal = new Matrix3f();

    public RingCreate610CarriageBogeyEmbedding(VisualizationContext parent) {
        owned = new RingCreate610OwnedResource<>(
                parent.createEmbedding(parent.renderOrigin()),
                embedding -> embedding.transforms(pose, normal),
                VisualEmbedding::delete);
    }

    public VisualizationContext context() {
        return owned.value();
    }

    public boolean update(
            Vec3 anchor, Vec3 camera, Vec3i renderOrigin, RingGeometry geometry) {
        requireLive();
        boolean curved = RingCreate610FlywheelTransform.setCurvedPointEmbedding(
                pose, normal, anchor, camera, renderOrigin, geometry);
        owned.value().transforms(pose, normal);
        return curved;
    }

    public void identity() {
        requireLive();
        pose.identity();
        normal.identity();
        owned.value().transforms(pose, normal);
    }

    public void delete() {
        owned.delete();
    }

    public void deleteSuppressing(Throwable primary) {
        owned.deleteSuppressing(primary);
    }

    boolean deleted() {
        return owned.deleted();
    }

    private void requireLive() {
        if (owned.deleted())
            throw new IllegalStateException("carriage bogey embedding is deleted");
    }
}
