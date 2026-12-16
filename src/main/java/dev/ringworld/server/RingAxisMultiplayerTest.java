package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Opt-in dedicated fixture. Only the initial poses and the Elytra launch are staged. */
final class RingAxisMultiplayerTest {
    private static RingMultiplayerReadinessGate readiness;
    private static boolean ready;
    private static int leg;
    private static int age;
    private static boolean boosted;

    static void tick(ServerLevel world, RingGeometry ring, ServerPlayer a, ServerPlayer b,
                     BiPredicate<String, String> passed) {
        if (leg == 8 || a == null || b == null
                || !passed.test("A", "client_ready") || !passed.test("B", "client_ready")) return;
        ServerPlayer flyer = leg < 4 ? a : b;
        ServerPlayer observer = leg < 4 ? b : a;
        String role = leg < 4 ? "A" : "B";
        int mode = leg % 4;
        double start = ring.circumferenceBlocks() * (leg % 2 == 0 ? 0.25 : 0.75) + 0.5;
        double target = ring.wrapX(start + ring.circumferenceBlocks() * 0.5);
        double centre = ring.physicalCenterY();
        double z = 2.5 + 2 * leg;
        // The two staging teleports can generate distant columns in the same
        // tick. Put both players in the launch area, then use the seam fixture's
        // server pacing gate before inviting either client to start moving.
        if (!ready) {
            if (readiness == null) {
                readiness = new RingMultiplayerReadinessGate();
                for (var player : new ServerPlayer[]{a, b}) {
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.teleportTo(world, player == a ? start : target, centre - 12, z,
                            Set.of(), 0, 0, false);
                }
            }
            var result = readiness.observe(System.nanoTime());
            if (result == RingMultiplayerReadinessGate.Result.WARMING) return;
            if (result == RingMultiplayerReadinessGate.Result.TIMED_OUT)
                throw new IllegalStateException("Axis launch area never reached stable tick pacing");
            ready = true;
            RingWorldMod.LOGGER.info("[axis-pair] launch area ready after {} ticks, longest interval {} ms",
                    readiness.observedTicks(), readiness.longestTickIntervalNanos() / 1_000_000);
        }
        if (++age == 1) {
            boosted = false;
            for (var player : new ServerPlayer[]{flyer, observer}) {
                player.stopFallFlying();
                player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                player.setGameMode(player == observer || mode == 2 ? GameType.SPECTATOR
                        : mode == 3 ? GameType.SURVIVAL : GameType.CREATIVE);
                if (player.getAbilities().mayfly) {
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                }
                player.setDeltaMovement(Vec3.ZERO);
            }
            if (mode == 3) flyer.setItemSlot(EquipmentSlot.CHEST,
                    new ItemStack(RingWorldVanillaFixtureRegistries.item("elytra")));
            observer.teleportTo(world, target, centre - 11, z + 13, Set.of(), 180, -29, false);
            flyer.teleportTo(world, start, centre - (mode == 3 ? 3 : 12), z, Set.of(),
                    -90, mode == 0 ? -90 : -67, false);
            RingWorldMod.LOGGER.info("[axis-pair] staging leg={} flyer={} start={} target={}", leg, role, start, target);
        }
        if (mode == 3 && !boosted && passed.test(role, "boost_" + leg)) {
            flyer.startFallFlying();
            flyer.setDeltaMovement(0.32, 2.4, 0);
            flyer.connection.send(new ClientboundSetEntityMotionPacket(flyer));
            boosted = true;
        }
        if (age > 800) throw new IllegalStateException("Axis flight timed out at leg " + leg);
        if (!passed.test(role, "flight_" + leg)
                || !passed.test(leg < 4 ? "B" : "A", "observed_" + leg)) return;
        if (Math.abs(flyer.getX() - target) > 90 || flyer.getEyeY() >= centre || flyer.getXRot() < 60)
            throw new IllegalStateException("Wrong server arrival " + flyer.position());
        RingWorldMod.LOGGER.info("[axis-pair] confirmed leg={} server={} pitch={}",
                leg, flyer.position(), flyer.getXRot());
        age = 0;
        if (++leg == 8) {
            RingWorldMod.LOGGER.info("[axis-pair] PASS");
            world.getServer().halt(false);
        }
    }
}
