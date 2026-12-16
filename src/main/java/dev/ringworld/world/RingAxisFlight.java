package dev.ringworld.world;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Experimental diameter flight. The eye is the pivot, not the player's feet. */
public final class RingAxisFlight {
    private RingAxisFlight() {}

    public static boolean eligible(Player player) {
        return player.isAlive() && !player.isPassenger() && !player.isVehicle()
                && (player.isSpectator() || player.isFallFlying() || (player.isCreative() && player.getAbilities().flying));
    }

    public static boolean crossing(RingGeometry ring, double worldTop, double previousEye, double eye) {
        double centre = ring.physicalCenterY();
        // Leave headroom for the player on both sides, including a fast spectator step.
        return !ring.toroidal() && centre > worldTop + 32 && previousEye < centre && eye >= centre
                && eye - previousEye <= 24.0;
    }

    /**
     * A new tracking pair can start with the mover's last transmitted position,
     * still on the departing side. Absolute player updates on the arriving side
     * must use the observer's chart. Never interpolate across hemispheres.
     */
    public static double remoteArrivalX(RingGeometry ring, double observerX, double previousX, double targetX) {
        double nearby = ring.nearestImageX(targetX, observerX);
        return Math.abs(nearby - previousX) >= ring.circumferenceBlocks() * 0.25
                ? nearby : Double.NaN;
    }

    public static Vec3 mirror(Vec3 feet, double shiftX, double pivotY) {
        return new Vec3(feet.x + shiftX, 2.0 * pivotY - feet.y, feet.z);
    }

    public static Vec3 velocity(Vec3 motion) {
        return new Vec3(-motion.x, -motion.y, motion.z);
    }

    public static void fold(Player player, RingGeometry ring, boolean canonical, float yawOffset) {
        double shift = ring.circumferenceBlocks() * 0.5;
        if (ring.wrapX(player.getX()) >= shift) shift = -shift;
        if (canonical) shift = ring.wrapX(player.getX() + shift) - player.getX();
        double pivot = ring.physicalCenterY() - player.getEyeHeight();
        Vec3 old = mirror(new Vec3(player.xo, player.yo, player.zo), shift, pivot);
        Vec3 next = mirror(player.position(), shift, pivot);
        float yaw = yawOffset - player.getYRot();
        float pitch = -player.getXRot();
        player.xo = old.x;
        player.yo = old.y;
        player.xOld += shift;
        player.yOld = 2.0 * pivot - player.yOld;
        player.yRotO = yawOffset - player.yRotO;
        player.xRotO = -player.xRotO;
        player.setPos(next);
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yHeadRot = yaw;
        player.yHeadRotO = player.yRotO;
        player.yBodyRot = yaw;
        player.yBodyRotO = player.yRotO;
        player.setDeltaMovement(velocity(player.getDeltaMovement()));
        player.resetFallDistance();
    }

    public static double glideCosine(double normalizedDot) {
        return Math.max(-1.0, Math.min(1.0, normalizedDot));
    }

    public static float poleOffset(float pitch) {
        return Math.abs(pitch) == 90f ? 180f : 0f;
    }

    public static double smooth(double t) {
        t = Math.max(0.0, Math.min(1.0, t));
        return t * t * (3 - 2 * t);
    }
}
