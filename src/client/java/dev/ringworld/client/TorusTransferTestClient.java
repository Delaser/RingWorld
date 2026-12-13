package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.compat.Screenshot;
import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingTorusPortals;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;

/** Opt-in test in disposable integrated saves only. Real portal contact and player movement. */
final class TorusTransferTestClient {
    private volatile int phase;
    private volatile boolean busy;
    private volatile String error;
    private int ticks, wait, entered;
    private int lastTick = -1;
    private int positive, negative;
    private BlockPos entry, exit;
    private boolean captured;
    private int lastPhase = -1;

    boolean tick(Minecraft client) {
        if (error != null || ++ticks > 2000) {
            client.options.keyUp.setDown(false);
            client.options.keyDown.setDown(false);
            RingWorldMod.LOGGER.error("[torus-trip] FAILED phase={} reason={}", phase, error);
            client.stop();
            return true;
        }
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null || client.screen != null) return true;
        if (!server.getWorldData().getLevelName().equals("Disposable Torus Railway")) {
            throw new IllegalStateException("Requires the disposable torus test world");
        }
        if (phase != lastPhase) {
            lastPhase = phase;
            captured = false;
            wait = 0;
            RingWorldMod.LOGGER.info("[torus-trip] phase={} client={} position={}", phase, client.level.dimension(), client.player.position());
        }
        wait++;
        boolean nether = client.level.dimension() == Level.NETHER;
        // A fast client may already show the Overworld before the server-side
        // return assertion runs. Keep polling the arrival in either dimension.
        if (phase >= 2 && phase <= 4 && !nether || phase == 6 && nether) return true;
        client.options.keyUp.setDown(phase == 3 && wait > 20);
        client.options.keyDown.setDown(phase == 4 && wait > 7);
        if (!captured && ((phase == 2 || phase == 6) && wait >= 35 ||
                (phase == 3 || phase == 4) && wait >= 10 && Math.abs(client.player.getX() - Math.rint(
                        client.player.getX() / 2048) * 2048) < .6)) {
            Screenshot.grab(client.gameDirectory, "trip-" + phase + ".png", client.getMainRenderTarget(), 1,
                    message -> RingWorldMod.LOGGER.info("[torus-trip] {}", message.getString()));
            captured = true;
        }
        if (phase == 6 && wait >= 60) {
            RingWorldMod.LOGGER.info("[torus-trip] PASS portals and both diagonal directions");
            client.stop();
            return true;
        }
        if (busy || ticks < 50 || phase == 6) return true;
        var id = client.player.getUUID();
        int elapsed = wait;
        busy = true;
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(id);
                if (player != null && player.tickCount != lastTick) {
                    lastTick = player.tickCount;
                    check(player, elapsed);
                }
            } catch (Exception problem) {
                error = problem.toString();
                RingWorldMod.LOGGER.error("[torus-trip] check failed", problem);
            } finally { busy = false; }
        });
        return true;
    }

    private void check(ServerPlayer player, int elapsed) {
        var world = player.serverLevel();
        var server = world.getServer();
        var ring = RingNether.geometry(server);
        if (ring == null || ring.circumferenceBlocks() != 2048) throw new IllegalStateException("Wrong topology");
        var nether = server.getLevel(Level.NETHER);
        int c = ring.circumferenceBlocks(), w = ring.widthBlocks();
        double dx = ring.nearestImageX(player.getX(), 0);
        double dz = ring.nearestImageZ(player.getZ(), 0);
        if (elapsed % 60 == 0) RingWorldMod.LOGGER.info("[torus-trip] phase={} t={} position={} cooldown={}", phase, elapsed, player.position(), player.getPortalCooldown());
        switch (phase) {
            case 0 -> {
                if (world != server.overworld()) throw new IllegalStateException("Start in Overworld");
                entry = new BlockPos(c-1, 106, 0);
                exit = RingTorusPortals.target(ring, entry, true);
                platform(world, entry);
                platform(nether, exit);
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(c-.5, 106, .5);
                entered = server.getTickCount();
                phase++;
            }
            case 1 -> {
                if (world != nether) return;
                verifyArrival(player, exit, server.getTickCount() - entered);
                player.connection.teleport(exit.getX()+.5, 106, exit.getZ()+2.5, 180, 0);
                phase++;
            }
            case 2 -> {
                if (elapsed < 50) return;
                for (int x=-12; x<=12; x++) for (int z=-12; z<=12; z++) {
                    var p = new BlockPos(ring.wrapBlockX(x), 147, ring.wrapBlockZ(z));
                    world.setBlock(p, (x == 0 || z == 0 ? Blocks.GOLD_BLOCK : Blocks.QUARTZ_BLOCK).defaultBlockState(), 3);
                }
                player.setGameMode(GameType.CREATIVE);
                player.connection.teleport(c-5.5, 148, w-5.5, -45, 28);
                phase++;
            }
            case 3, 4 -> {
                if (elapsed <= 6) return;
                if (Math.abs(dx-dz)>1.4 || player.getY()<147.9 || Math.abs(dx)>10)
                    throw new IllegalStateException("Left diagonal " + player.position());
                if (phase == 3 && dx > 4 && dz > 4 && player.getX()<10 && player.getZ()<10) {
                    positive++;
                    RingWorldMod.LOGGER.info("[torus-trip] southeast {}", player.position());
                    phase++;
                } else if (phase == 4 && dx < -4 && dz < -4 && player.getX()>c-10 && player.getZ()>w-10) {
                    negative++;
                    RingWorldMod.LOGGER.info("[torus-trip] northwest {}", player.position());
                    player.connection.teleport(exit.getX()+.5,106,exit.getZ()+.5,180,0);
                    player.setGameMode(GameType.SURVIVAL);
                    entered = server.getTickCount();
                    phase++;
                }
            }
            case 5 -> {
                if (world != server.overworld()) return;
                verifyArrival(player, entry, server.getTickCount()-entered);
                if (positive!=1 || negative!=1 || !exit.equals(RingTorusPortals.get(world).lookup(entry))
                        || !entry.equals(RingTorusPortals.get(nether).lookup(exit)))
                    throw new IllegalStateException("Frame link or leg count");
                player.connection.teleport(c-1.5,106,2.5,180,0);
                phase++;
            }
        }
    }

    private static void verifyArrival(ServerPlayer player, BlockPos expected, int elapsed) {
        var ring = RingNether.geometry(player.serverLevel().getServer());
        RingWorldMod.LOGGER.info("[torus-trip] arrival expected={} actual={} elapsed={}",expected,player.position(),elapsed);
        if (elapsed<80 || Math.abs(ring.nearestImageX(player.getX(),expected.getX())-expected.getX())>2
                || Math.abs(player.getZ()-expected.getZ())>2 || Math.abs(player.getY()-expected.getY())>1)
            throw new IllegalStateException("Unexpected arrival");
    }

    private static void platform(ServerLevel world, BlockPos foot) {
        var ring = dev.ringworld.server.RingWorldServer.geometryFor(world);
        for (int dy=-1; dy<=4; dy++) for (int x=-3; x<=4; x++) for (int z=-3; z<=3; z++) {
            var p = new BlockPos(ring.wrapBlockX(foot.getX()+x),foot.getY()+dy,ring.wrapBlockZ(foot.getZ()+z));
            boolean frame = z==0 && x>=-1 && x<=2 && dy<=3 && (x==-1 || x==2 || dy==-1 || dy==3);
            world.setBlock(p, (frame ? Blocks.OBSIDIAN : dy==-1 ? Blocks.STONE : Blocks.AIR).defaultBlockState(),2);
        }
        for (int dy=0;dy<3;dy++) for (int x=0;x<2;x++)
            world.setBlock(new BlockPos(ring.wrapBlockX(foot.getX()+x),foot.getY()+dy,foot.getZ()),
                    Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X),2);
    }
}
