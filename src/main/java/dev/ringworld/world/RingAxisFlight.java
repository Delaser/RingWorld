package dev.ringworld.world;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Diameter flight. The eye is the pivot, not the player's feet. */
public final class RingAxisFlight {
    private RingAxisFlight() {}

    /** Capability belongs to a connection, so a respawn keeps it and a reconnect renegotiates it. */
    public interface Session {
        void ringworld$enableAxisFlight();
    }

    public static boolean eligible(Player player) {
        return player.isAlive() && !player.isPassenger() && !player.isVehicle()
                && (player.isSpectator() || player.isFallFlying() || (player.isCreative() && player.getAbilities().flying));
    }

    public static boolean crossing(RingGeometry ring, double worldTop, double previousEye, double eye) {
        double centre = ring.physicalCenterY();
        // Leave headroom for the player on both sides, including a fast spectator step.
        return centre > worldTop + 32 && previousEye < centre && eye >= centre
                && eye - previousEye <= 24.0;
    }

    public static Vec3 mirror(Vec3 feet, double shiftX, double pivotY) {
        return new Vec3(feet.x + shiftX, 2.0 * pivotY - feet.y, feet.z);
    }

    public static Vec3 velocity(Vec3 motion) {
        return new Vec3(-motion.x, -motion.y, motion.z);
    }

    static double chartShift(RingGeometry ring, double x, boolean canonical) {
        double half = ring.circumferenceBlocks() * 0.5;
        double shift = ring.wrapX(x) < half ? half : -half;
        return canonical ? ring.wrapX(x + shift) - x : shift;
    }

    public static void fold(Player player, RingGeometry ring, boolean canonical, float yawOffset) {
        double shift = chartShift(ring, player.getX(), canonical);
        double pivot = ring.physicalCenterY() - player.getEyeHeight();
        Vec3 old = mirror(player.oldPosition(), shift, pivot);
        Vec3 next = mirror(player.position(), shift, pivot);
        float yaw = yawOffset - player.getYRot();
        float pitch = -player.getXRot();
        player.setOldPosAndRot(old, yawOffset - player.yRotO, -player.xRotO);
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

    public static float poleOffset(float pitch) {
        return Math.abs(pitch) == 90f ? 180f : 0f;
    }

    public static double smooth(double t) {
        t = Math.clamp(t, 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }
}
