package dev.ringworld.client.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Temporary client coordinates only. Nothing here writes back to track points or bogeys. */
public final class TrainRenderCoordinates {
    private TrainRenderCoordinates() { }

    private static RingGeometry geometry() {
        var world = Minecraft.getInstance().level;
        return world != null && world.dimension() == Level.OVERWORLD ? ClientRingState.geometry() : null;
    }

    public static Object contact(Object trailing, Object leading, Object owner) {
        var world = ((Entity) owner).level();
        if (!world.isClientSide || world != Minecraft.getInstance().level) return trailing;
        return near(trailing, leading);
    }

    public static Object near(Object value, Object reference) {
        if (!(value instanceof Vec3 point) || !(reference instanceof Vec3 origin)) return value;
        var ring = geometry();
        if (ring == null) return point;
        double x = ring.nearestImageX(point.x, origin.x);
        return x == point.x ? point : new Vec3(x, point.y, point.z);
    }

    public static Object endpoint(Object value, Object eye, Object entity, float partialTick) {
        var ring = geometry();
        if (ring == null) return value;
        Vec3 camera = (Vec3) eye;
        Vec3 owner = ((Entity) entity).getPosition(partialTick);
        var pose = RingDistortionTuning.object(ring, camera,
                owner.x - camera.x, owner.y - camera.y, owner.z - camera.z);
        return camera.add(pose.rigidAttachment(ring, owner, (Vec3) value));
    }

    public static Object secondHead(Object translated, Object endpoint) {
        // The second endpoint already includes its own carriage's translation.
        return geometry() == null ? translated : endpoint;
    }
}
