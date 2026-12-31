package dev.ringworld.world;

/** Absolute control points and movement history have to use one local chart. */
public final class RingCameraSpace {
    /** An authorized camera with its own chunk stream, independent of the body cache. */
    public interface Secondary {
    }

    public interface Grants {
        RingChunkFilter ringworld$cameraGrant(net.minecraft.server.level.ServerPlayer player);
    }

    private RingCameraSpace() {}

    public static double x(RingGeometry ring, double value, double eye) {
        return ring == null || !Double.isFinite(value) || !Double.isFinite(eye)
                ? value : ring.nearestImageX(value, eye);
    }

    public static double z(RingGeometry ring, double value, double eye) {
        return ring == null || !ring.toroidal() || !Double.isFinite(value) || !Double.isFinite(eye)
                ? value : ring.nearestImageZ(value, eye);
    }
}
