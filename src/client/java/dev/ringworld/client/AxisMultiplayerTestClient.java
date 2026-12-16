package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.net.RingMultiplayerTestPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Quaternionf;

/** Both real clients fly four legs, then verify the other player's arrival. */
public final class AxisMultiplayerTestClient {
    private static int positionPackets;
    private static int baseline;
    private static int leg;
    private static int age;
    private static int after;
    private static int seen;
    private static Quaternionf previous;

    public static void positionPacket() {
        positionPackets++;
    }

    private static void snap(Minecraft client, String name) {
        RingMinecraftClientAccess.grabScreenshot(client.gameDirectory, "axis-" + leg + "-" + name + ".png",
                RingMinecraftClientAccess.mainRenderTarget(client), 1,
                message -> RingWorldMod.LOGGER.info("[axis-pair] {}", message.getString()));
    }

    private static void pass(String role, String result) {
        RingClientPayloadTransport.send(new RingMultiplayerTestPayload(role, result + leg, true, age));
        RingWorldMod.LOGGER.info("[axis-pair] {}{} age={}", result, leg, age);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException("Centre crossing " + leg + " " + message);
    }

    static boolean finish(Minecraft client) {
        if (leg != 8) return false;
        // The observer usually finishes first. Stay connected until the server
        // has verified the last flight, including input and the destination chunk.
        if (client.level == null) client.stop();
        return true;
    }

    static void tick(Minecraft client, String role) {
        client.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
        var p = client.player;
        var ring = ClientRingState.geometry();
        if (p == null || ring == null || leg == 8) return;
        boolean flying = role.equals("A") == (leg < 4);
        int mode = leg % 4;
        double start = ring.circumferenceBlocks() * (leg % 2 == 0 ? 0.25 : 0.75) + 0.5;
        double target = ring.wrapX(start + ring.circumferenceBlocks() * 0.5);
        double z = 2.5 + 2 * leg + (flying ? 0 : 13);
        if (age == 0) {
            // The staging teleport can put the client in an ungenerated column.
            // Wait for that chunk before driving input, as a real joined player would.
            if (!client.level.getChunkSource().hasChunk(p.blockPosition().getX() >> 4, p.blockPosition().getZ() >> 4)
                    || Math.abs(ring.shortestCircumferenceDelta(p.getX(), flying ? start : target)) > 1
                    || Math.abs(p.getZ() - z) > 0.5 || p.getY() < ring.physicalCenterY() - 24
                    || (flying ? p.getXRot() > -60 : !p.isSpectator())
                    || (flying && mode == 3 && p.getItemBySlot(EquipmentSlot.CHEST).isEmpty())) return;
            previous = null;
            after = -1;
            seen = 0;
            require(ClientRingState.axisFlightEnabled(), "missing capability");
        }
        require(++age < 480, "timeout");
        if (!flying) {
            var remote = client.level.players().stream().filter(x -> x != p
                    && x.getName().getString().equals("RingTester" + (leg < 4 ? "A" : "B"))).findFirst().orElse(null);
            if (remote == null || remote.distanceTo(p) > 35 || Math.abs(remote.getX() - p.getX()) > 25
                    || remote.getXRot() < 25) return;
            if (++seen == 3) snap(client, "observer");
            if (seen == 5) {
                RingWorldMod.LOGGER.info("[axis-pair] observer leg={} remote={} pitch={}", leg, remote.position(), remote.getXRot());
                pass(role, "observed_");
                age = 0;
                leg++;
            }
            return;
        }
        if (age < 7) return;
        if (age == 7) {
            require(positionPackets > 0, "missing position instrumentation");
            baseline = positionPackets;
        }
        if (mode == 3 && age == 9) pass(role, "boost_");
        if (mode != 3) client.options.keyJump.setDown(age > 16 && (after < 10 || after >= 45 && after < 48));
        var camera = RingMinecraftClientAccess.camera(client);
        var frame = new Quaternionf().rotationZ((float)ring.angleAt(camera.position().x)).mul(camera.rotation()).normalize();
        float roll = ((RingDistortionTuning.AxisView)p).ringworld$roll(1f);
        if (after < 0 && Math.abs(ring.shortestCircumferenceDelta(p.getX(), target)) < 80) {
            require(previous != null && p.getXRot() > 60 && p.getDeltaMovement().y < 0, "arrival pose");
            require(mode != 3 || p.isFallFlying(), "lost Elytra flight");
            after = 0;
        }
        if (after >= 0) after++;
        float dot = previous == null ? 1 : Math.abs(frame.dot(previous));
        require(positionPackets == baseline, "server position correction");
        if (after >= 1 && after <= 5) {
            RingWorldMod.LOGGER.info("[axis-pair] leg={} after={} dot={} pitch={} vy={} roll={}",
                    leg, after, dot, p.getXRot(), p.getDeltaMovement().y, roll);
            require(dot > 0.985f, "camera jump");
        }
        if (after == 6 && mode != 3) require(p.getDeltaMovement().y < 0, "held jump reversed");
        if (after == 49 && mode != 3) require(p.getDeltaMovement().y > 0, "jump did not rearm");
        if (age == (mode == 3 ? 9 : 40)) {
            require(after < 0, "approach was already on the opposite side");
            snap(client, "approach");
        }
        if (after == 3) snap(client, "arrival");
        previous = frame;
        if (after >= 68 && client.level.getChunkSource().hasChunk(p.blockPosition().getX() >> 4, p.blockPosition().getZ() >> 4)) {
            require(Math.abs(roll) < 0.001, "residual roll");
            pass(role, "flight_");
            client.options.keyJump.setDown(false);
            age = 0;
            leg++;
        }
    }
}
