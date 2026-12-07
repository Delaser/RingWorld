package dev.ringworld.client.compat;

import dev.engine_room.flywheel.api.visual.EntityVisual;
import dev.engine_room.flywheel.api.visualization.EntityVisualizer;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.world.entity.Entity;

/** Associate a root embedding with the entity visual which created it on this worker. */
public final class FlywheelEntityEmbeddings {
    public interface Owned {
        void ringworld$setOwner(Entity entity);
    }

    public interface Program {
        void setVec3(String name, float x, float y, float z);
    }

    private record Creation(VisualizationContext context, Entity entity) { }
    private static final ThreadLocal<Creation> CREATING = new ThreadLocal<>();

    private FlywheelEntityEmbeddings() { }

    public static EntityVisual<?> create(EntityVisualizer<Entity> visualizer, VisualizationContext context,
                                         Entity entity, float partialTick) {
        Creation previous = CREATING.get();
        CREATING.set(new Creation(context, entity));
        try {
            return visualizer.createVisual(context, entity, partialTick);
        } finally {
            if (previous == null) CREATING.remove();
            else CREATING.set(previous);
        }
    }

    public static void attachRoot(Object context, Object embedding) {
        Creation creation = CREATING.get();
        if (creation != null && creation.context() == context && embedding instanceof Owned owned) {
            owned.ringworld$setOwner(creation.entity());
        }
    }
}
