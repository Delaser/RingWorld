package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackNode;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Supplies compact whole-edge images to Create's unchanged intersection algorithm. */
public final class RingCreate610TrackIntersections {
    private RingCreate610TrackIntersections() { }

    public static Vec3 firstStart(TrackEdge edge, TrackNode first) {
        requireReady(edge);
        return first.getLocation().getLocation();
    }

    public static Vec3 firstEnd(TrackEdge edge, TrackNode second) {
        RingCreate610TrackEdgeAccess access = requireReady(edge);
        return second.getLocation().getLocation().add(
                (double) access.ringworld$xWindingLaps()
                        * access.ringworld$trackSchemaOrNull().circumferenceBlocks(),
                0.0, 0.0);
    }

    public static Vec3 otherStart(
            TrackEdge firstEdge, TrackNode firstStart, TrackNode firstEnd,
            TrackEdge otherEdge, TrackNode otherStart, TrackNode otherEnd) {
        return otherStart.getLocation().getLocation().add(
                shift(firstEdge, firstStart, firstEnd, otherEdge, otherStart, otherEnd),
                0.0, 0.0);
    }

    public static Vec3 otherEnd(
            TrackEdge firstEdge, TrackNode firstStart, TrackNode firstEnd,
            TrackEdge otherEdge, TrackNode otherStart, TrackNode otherEnd) {
        RingCreate610TrackEdgeAccess access = requireReady(otherEdge);
        double localX = otherEnd.getLocation().getLocation().x
                + (double) access.ringworld$xWindingLaps()
                        * access.ringworld$trackSchemaOrNull().circumferenceBlocks();
        return new Vec3(localX + shift(
                firstEdge, firstStart, firstEnd, otherEdge, otherStart, otherEnd),
                otherEnd.getLocation().getLocation().y,
                otherEnd.getLocation().getLocation().z);
    }

    public static AABB shiftOtherBounds(
            AABB bounds,
            TrackEdge firstEdge, TrackNode firstStart, TrackNode firstEnd,
            TrackEdge otherEdge, TrackNode otherStart, TrackNode otherEnd) {
        return bounds.move(shift(
                firstEdge, firstStart, firstEnd, otherEdge, otherStart, otherEnd),
                0.0, 0.0);
    }

    public static Vec3 shiftOtherSample(
            Vec3 sample,
            TrackEdge firstEdge, TrackNode firstStart, TrackNode firstEnd,
            TrackEdge otherEdge, TrackNode otherStart, TrackNode otherEnd) {
        return sample.add(shift(
                firstEdge, firstStart, firstEnd, otherEdge, otherStart, otherEnd),
                0.0, 0.0);
    }

    private static double shift(
            TrackEdge firstEdge, TrackNode firstStart, TrackNode firstEnd,
            TrackEdge otherEdge, TrackNode otherStart, TrackNode otherEnd) {
        RingCreate610TrackEdgeAccess first = requireReady(firstEdge);
        RingCreate610TrackEdgeAccess other = requireReady(otherEdge);
        RingTrackCompatibilitySchema schema = first.ringworld$trackSchemaOrNull();
        schema.requireCompatible(other.ringworld$trackSchemaOrNull());
        double firstMid = (firstStart.getLocation().getLocation().x
                + firstEnd.getLocation().getLocation().x
                + (double) first.ringworld$xWindingLaps()
                        * schema.circumferenceBlocks()) * 0.5;
        double otherMid = (otherStart.getLocation().getLocation().x
                + otherEnd.getLocation().getLocation().x
                + (double) other.ringworld$xWindingLaps()
                        * schema.circumferenceBlocks()) * 0.5;
        return RingCreate610TrackRuntime.nearestPeriodicX(otherMid, firstMid, schema) - otherMid;
    }

    private static RingCreate610TrackEdgeAccess requireReady(TrackEdge edge) {
        RingCreate610TrackEdgeAccess access = (RingCreate610TrackEdgeAccess) edge;
        if (!access.ringworld$trackReady())
            throw new IllegalStateException("Create intersection edge is pending RingWorld geometry");
        return access;
    }
}
