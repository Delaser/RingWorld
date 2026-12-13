package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.compat.Screenshot;
import dev.ringworld.server.RingWorldServer;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only for the disposable integrated Create profile. Never move a contraption from this test. */
final class FactoryCrossingReview {
    private static final FactoryCrossingReview INSTANCE = new FactoryCrossingReview();
    private volatile String failure;
    private volatile boolean pending, ready, reversed;
    private volatile int age;
    private volatile UUID piston, gantry;
    private volatile boolean reverseRequest, motion, logistics;
    private boolean outbound;
    private static final boolean FLOW = Boolean.getBoolean("ringworld.reviewFlow");
    private final long[] initialVolume = new long[4];
    private final long[] volume = new long[4];
    private volatile int frame;
    private int pause, ticks;
    private boolean finished;
    private volatile boolean sentOutbound, sentReturn;
    private boolean linked = true;
    private boolean chartIntact = true;
    private double largestStep;
    private ArmorStand camera;

    static boolean tick(Minecraft client) {
        return INSTANCE.update(client);
    }

    private boolean update(Minecraft client) {
        if (finished) return true;
        try {
            if (client.options.getSoundSourceVolume(SoundSource.MASTER) != 0) throw new IllegalStateException("not muted");
            if (++ticks > 2000) throw new IllegalStateException("timeout");
            if (failure != null) throw new IllegalStateException(failure);
            var server = client.getSingleplayerServer();
            if (server == null || ticks < 50) return true;
            if (Boolean.getBoolean("ringworld.reviewViaduct")) return viaduct(client);
            if (FLOW && !ready && (ClientRingState.terrainAtlas() == null
                    || !ClientRingState.terrainAtlas().isComplete())) return true;
            if (frame < 9 && !pending && age <= 540) {
                pending = true;
                server.execute(() -> {
                    try {
                        step(server.overworld());
                    } catch (Throwable problem) {
                        failure = problem.toString();
                        RingWorldMod.LOGGER.error("[works] server failure", problem);
                    } finally {
                        pending = false;
                    }
                });
            }
            if (!ready) return true;
            if (frame < 7) {
                view(client, 0, 149, -17);
                Entity p = null, g = null;
                for (Entity entity : client.level.entitiesForRendering()) {
                    if (entity.getUUID().equals(piston)) p = entity;
                    if (entity.getUUID().equals(gantry)) g = entity;
                }
                if (p != null && g != null) {
                    var ring = ClientRingState.geometry();
                    double px = ring.nearestImageX(p.getX(), 0);
                    double gx = ring.nearestImageX(g.getX(), 0);
                    largestStep = Math.max(largestStep, Math.max(Math.abs(p.getX() - p.xOld), Math.abs(g.getX() - g.xOld)));
                    if (chartIntact && (Math.abs(p.getX() - camera.getX() - px) > 0.01
                            || Math.abs(g.getX() - camera.getX() - gx) > 0.01)) {
                        // Retain the remaining frames for a failed visual comparison.
                        chartIntact = false;
                        RingWorldMod.LOGGER.error("[works] wrong client chart at {} / {}", p.getX(), g.getX());
                    }
                    if (ticks % 10 == 0) RingWorldMod.LOGGER.info("[works] client {} p={} g={}", frame, px, gx);
                    boolean take = switch (frame) {
                        case 0 -> px >= -9.5 && px < -2 && gx > 2;
                        case 1 -> px >= -0.5;
                        case 2 -> px > 3 && gx < -3;
                        case 3 -> reversed && px < 2;
                        case 4 -> px < -0.5;
                        case 5 -> px < -4 && gx > 4;
                        case 6 -> px < -7 && gx > 7;
                        default -> false;
                    };
                    if (take) {
                        RingWorldMod.LOGGER.info("[works] capture={} pistonX={} gantryX={} reverse={}", frame, px, gx, reversed);
                        RingWorldMod.LOGGER.info("[works] piston={} prev={} box={} camera={} gantry={}",p.getX(),p.xOld,p.getBoundingBox(),camera.getX(),g.getX());
                        capture(client);
                        if (frame == 3) reverseRequest = true;
                    }
                }
                if (age > 510 && frame < 7) {
                    throw new IllegalStateException("incomplete motion at frame " + frame);
                }
            } else if (frame < 9) {
                if (FLOW && age < 285) return true;
                view(client, frame == 7 ? 0 : 32, 148, 5);
                if (++pause >= 30) {
                    int localX = (int) ClientRingState.geometry().nearestImageX(frame == 7 ? 0 : 32,client.player.getX());
                    for (int y : new int[]{139,157}) {
                        var block = client.level.getBlockEntity(new BlockPos(localX, y, 24));
                        var part = (IMultiBlockEntityContainer) block;
                        var expected = new BlockPos(localX - 1, y, 24);
                        BlockPos stored = block == null ? null : NbtUtils.readBlockPos(block.saveWithFullMetadata(client.level.registryAccess()), "Controller").orElse(null);
                        linked &= part != null && expected.equals(part.getController())
                                && pos(localX - 1, y, 24).equals(stored);
                        RingWorldMod.LOGGER.info("[works] localX={} clientController={} stored={} linked={}",
                                localX, part == null ? null : part.getController(), stored, linked);
                    }
                    capture(client);
                    pause = 0;
                }
            } else if (++pause > 10 && !pending) {
                stop(client);
            }
        } catch (Throwable problem) {
            failure = problem.toString();
            stop(client);
        }
        return true;
    }

    /** Observe a copied rail world without placing blocks or moving the consist. */
    private boolean viaduct(Minecraft client) {
        var atlas = ClientRingState.terrainAtlas();
        if (atlas == null || !atlas.isComplete()) return true;
        if (frame == 4) {
            if (++pause < 15) return true;
            finished = true;
            client.setCameraEntity(client.player);
            RingWorldMod.LOGGER.info("[works] result=true complete Atlas, four viaduct views");
            client.stop();
            return true;
        }
        boolean wide = ClientRingState.geometry().widthBlocks() == 416;
        double x = switch (frame) { case 1 -> -40; case 2 -> 40; default -> 0; };
        double z = wide ? -17 : -51;
        view(client, x, wide ? 149 : 138, z);
        camera.moveTo(camera.getX(), camera.getY(), z, frame == 3 ? 22 : 0, wide ? 3 : 20);
        camera.setOldPosAndRot();
        if (++pause >= (frame == 0 ? 120 : 40)) {
            RingWorldMod.LOGGER.info("[works] viaduct={} camera={} complete=true", frame, camera.position());
            capture(client);
            pause = 0;
        }
        return true;
    }

    private void stop(Minecraft client) {
        finished = true;
        client.setCameraEntity(client.player);
        RingWorldMod.LOGGER.info("[works] maxStep={} linked={}", largestStep, linked);
        RingWorldMod.LOGGER.info("[works] result={} motion={} logistics={} frame={} error={}",
                motion && sentOutbound && sentReturn && chartIntact && largestStep < 2
                        && logistics && linked && frame == 9 && failure == null,
                motion, logistics, frame, failure);
        client.stop();
    }

    private void capture(Minecraft client) {
        String name = "works-" + frame++;
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), 1,
                message -> RingWorldMod.LOGGER.info("[works] screenshot {} {}", name, message.getString()));
    }

    private void view(Minecraft client, double x, double y, double z) {
        if (camera == null) camera = new ArmorStand(client.level, 0, 0, 0);
        camera.moveTo(ClientRingState.geometry().nearestImageX(x, client.player.getX()), y, z, 0, 3);
        camera.setOldPosAndRot();
        if (client.getCameraEntity() != camera) client.setCameraEntity(camera);
        client.options.hideGui = true;
    }

    private static BlockPos pos(int x, int y, int z) {
        return new BlockPos(Math.floorMod(x, 2048), y, z);
    }

    private static BlockState create(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", name)).defaultBlockState();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState prop(BlockState state, String key, String value) {
        for (var p : state.getProperties()) {
            if (p.getName().equals(key)) return state.setValue((net.minecraft.world.level.block.state.properties.Property)p,
                    (Comparable)p.getValue(value).orElseThrow());
        }
        throw new IllegalStateException("Unknown property " + key + " for " + state);
    }

    private static void speed(ServerLevel level, BlockPos p, int rpm) throws Exception {
        Object motor = level.getBlockEntity(p);
        var f = motor.getClass().getDeclaredField("generatedSpeed");
        f.setAccessible(true);
        var setting = f.get(motor);
        setting.getClass().getMethod("setValue", int.class).invoke(setting, rpm);
    }

    private static void motor(ServerLevel level, BlockPos p, Direction facing, int rpm) throws Exception {
        level.setBlockAndUpdate(p, prop(create("creative_motor"), "facing", facing.getName()));
        speed(level, p, rpm);
    }

    private static void payload(ServerLevel level, BlockPos base) {
        var markers = new BlockState[]{Blocks.GOLD_BLOCK.defaultBlockState(), Blocks.RED_CONCRETE.defaultBlockState(),
                Blocks.DIAMOND_BLOCK.defaultBlockState(), Blocks.CHEST.defaultBlockState()};
        for (int i = 0; i < markers.length; i++) {
            BlockPos p = base.above(i);
            level.setBlockAndUpdate(p, markers[i]);
            if (i > 0) level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(p.below(), p)));
        }
    }

    private static final BlockPos P = pos(-12, 144, 0);
    private static final BlockPos G = pos(12, 152, 0);
    private static final BlockPos DRIVE = pos(32, 152, -1);

    private static void machines(ServerLevel level) {
        level.setBlockAndUpdate(P, prop(prop(create("mechanical_piston"), "facing", "east"), "axis_along_first", "true"));
        for (int i = 1; i <= 30; i++) {
            level.setBlockAndUpdate(P.west(i), prop(create("piston_extension_pole"), "facing", "east"));
        }
        for (int i = -32; i <= 31; i++) {
            level.setBlockAndUpdate(pos(i, 152, -1), prop(prop(create("gantry_shaft"), "facing", "west"), "part", "middle"));
        }
        level.setBlockAndUpdate(G, prop(prop(create("gantry_carriage"), "facing", "south"), "axis_along_first", "true"));
        payload(level, P.east());
        payload(level, G.south());
        for (int y = 141; y <= 158; y++) level.setBlockAndUpdate(pos(0, y, 4),
                (y % 2 == 0 ? Blocks.SEA_LANTERN : Blocks.BLUE_CONCRETE).defaultBlockState());
    }

    private static void vault(ServerLevel level, int center, int y, int sign) {
        // Let ordinary placement and Create's own tick form the vault.
        for (int z = 24; z <= 25; z++) {
            for (int h = y; h <= y + 1; h++) {
                for (int x = center - 1; x <= center; x++) {
                    level.setBlockAndUpdate(pos(x, h, z), prop(create("item_vault"), "axis", "z"));
                }
            }
        }
        BlockPos top = pos(sign == 1 ? center - 1 : center, y + 2, 24);
        BlockPos bottom = pos(sign == 1 ? center : center - 1, y - 1, 25);
        level.setBlockAndUpdate(bottom, Blocks.HOPPER.defaultBlockState());
        level.setBlockAndUpdate(top, Blocks.HOPPER.defaultBlockState());
        ((HopperBlockEntity)level.getBlockEntity(top)).setItem(0, new ItemStack(sign == 1 ? Items.EMERALD : Items.DIAMOND, 3));
    }

    private static void water(ServerLevel level, int center, int y, int sign) {
        int pump = center - 2*sign;
        Direction direction = sign == 1 ? Direction.EAST : Direction.WEST;
        var source = pos(center - 5*sign, y, 24);
        for (Direction side : Direction.values()) if (side != direction)
            level.setBlockAndUpdate(source.relative(side), Blocks.GLASS.defaultBlockState());
        if (FLOW) {
            // A three-source trough renews the middle intake under vanilla water rules.
            for (Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH}) {
                BlockPos end = source.relative(side);
                for (Direction face : Direction.values()) if (face != side.getOpposite())
                    level.setBlockAndUpdate(end.relative(face), Blocks.GLASS.defaultBlockState());
                level.setBlockAndUpdate(end, Blocks.WATER.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(pos(center + 4*sign, y, 24), create("fluid_tank"));
        // setBlockAndUpdate bypasses placement. Supply every face explicitly,
        // including the last pipe which receives no subsequent neighbour update.
        BlockState straight = create("fluid_pipe");
        for (Direction side : Direction.values())
            straight = prop(straight, side.getName(), Boolean.toString(side.getAxis() == Direction.Axis.X));
        for (int x = -4; x <= 3; x++) {
            BlockState pipe = x == -2 ? prop(create("mechanical_pump"), "facing", direction.getName())
                    : straight;
            level.setBlockAndUpdate(pos(center + x*sign, y, 24), pipe);
        }
        level.setBlockAndUpdate(pos(pump, y+1, 24), prop(create("cogwheel"), "axis", "x"));
    }

    private boolean inspect(ServerLevel level, int center, int sign) throws Exception {
        int y = sign == 1 ? 139 : 157;
        var first = (IMultiBlockEntityContainer)level.getBlockEntity(pos(center-1, y, 24));
        var last = (IMultiBlockEntityContainer)level.getBlockEntity(pos(center, y, 24));
        var hopper = (HopperBlockEntity)level.getBlockEntity(pos(sign == 1 ? center : center-1, y-1, 25));
        var input = (HopperBlockEntity)level.getBlockEntity(pos(sign == 1 ? center-1 : center, y+2, 24));
        int pipeY = sign == 1 ? 145 : 151;
        Object dest = level.getBlockEntity(pos(center+4*sign, pipeY, 24));
        Object inventory = dest.getClass().getMethod("getTankInventory").invoke(dest);
        long amount = ((Number)inventory.getClass().getMethod("getFluidAmount").invoke(inventory)).longValue();
        int route = (center == 0 ? 0 : 2) + (sign == 1 ? 0 : 1);
        if (FLOW) {
            BlockPos outlet = pos(center + 3*sign, pipeY, 24);
            for (Direction side : Direction.values()) {
                if (side.getAxis() != Direction.Axis.X && !level.getFluidState(outlet.relative(side)).isEmpty()) {
                    throw new IllegalStateException("Unexpected discharge beside " + outlet + " on " + side);
                }
            }
        }
        volume[route] = amount;
        if (age == 165) initialVolume[route] = amount;
        Object pump = level.getBlockEntity(pos(center-2*sign, pipeY, 24));
        var expected = pos(center-1, y, 24);
        RingWorldMod.LOGGER.info("[works] route={} sign={} vault={} {} height={} input={} output={} pumpRPM={} fluid={}",
                center, sign, first.getController(), last.getController(), first.getHeight(), input.getItem(0), hopper.getItem(0),
                pump.getClass().getMethod("getSpeed").invoke(pump), amount);
        boolean joined = first.getWidth() == 2;
        for (int z = 24; z <= 25; z++) for (int h = y; h <= y+1; h++) for (int x = center-1; x <= center; x++) {
            var part = (IMultiBlockEntityContainer)level.getBlockEntity(pos(x,h,z));
            joined &= part != null && expected.equals(part.getController());
        }
        RingWorldMod.LOGGER.info("[works] joined={} center={} sign={} width={}", joined, center, sign, first.getWidth());
        return joined && first.getHeight() == 2 && expected.equals(first.getController()) && expected.equals(last.getController())
                && input.isEmpty() && hopper.getItem(0).is(sign == 1 ? Items.EMERALD : Items.DIAMOND)
                && hopper.getItem(0).getCount() == 3 && amount > 0
                && (!FLOW || (initialVolume[route] > 0 && amount > initialVolume[route]));
    }

    private static void resynchronize(ServerLevel level, Entity piston) throws Exception {
        Object actuator = level.getBlockEntity(P);
        actuator.getClass().getMethod("onStall").invoke(actuator);
        RingWorldMod.LOGGER.info("[works] actuator sync requested at server X={}", piston.getX());
    }

    private void step(ServerLevel level) throws Exception {
        if (++age == 1) {
            if (RingWorldServer.geometryFor(level).circumferenceBlocks() != 2048
                    || !level.getServer().getWorldData().getLevelName().contains("RingWorld Create Compatibility"))
                throw new IllegalStateException("Refusing non-fixture world");
            level.players().get(0).setGameMode(GameType.CREATIVE);
            level.setDayTime(6000L);
            level.setWeatherParameters(0, 0, false, false);
            machines(level);
            for (int center : new int[]{0,32}) for (int sign : new int[]{1,-1}) {
                vault(level,center,sign == 1 ? 139 : 157,sign);
                water(level,center,sign == 1 ? 145 : 151,sign);
            }
            ready = true;
        }
        if (age == 60) {
            for (int center : new int[]{0,32}) for (int sign : new int[]{1,-1}) {
                motor(level,pos(center-3*sign,sign == 1 ? 146 : 152,24),sign == 1 ? Direction.EAST : Direction.WEST,64);
            }
            motor(level, P.below(), Direction.UP, -64);
            motor(level, DRIVE, Direction.WEST, 64);
        }
        if (age < 61) return;
        if (piston == null || gantry == null) {
            for (Entity entity : level.getAllEntities()) {
                String type = entity.getClass().getSimpleName();
                if (type.equals("GantryContraptionEntity") && gantry == null && entity.getBlockY() == G.getY()) {
                    gantry = entity.getUUID();
                }
                if (type.equals("ControlledContraptionEntity") && piston == null && entity.getBlockY() == P.getY()) {
                    piston = entity.getUUID();
                }
            }
        }
        if (reverseRequest && !reversed) {
            speed(level, P.below(), 64);
            speed(level, DRIVE, -64);
            reversed = true;
        }
        var p = piston == null ? null : level.getEntity(piston);
        var g = gantry == null ? null : level.getEntity(gantry);
        if (p != null && g != null) {
            // Request a native ForceMovement packet during each leg. No position
            // or speed is supplied by the test and the motors continue to run.
            if (!reversed && !sentOutbound && p.getX() >= 2041 && p.getX() < 2046) {
                resynchronize(level, p);
                sentOutbound = true;
            } else if (reversed && !sentReturn && p.getX() > 0 && p.getX() < 3) {
                resynchronize(level, p);
                sentReturn = true;
            }
        }
        if (age % 10 == 0)
            RingWorldMod.LOGGER.info("[works] server age={} p={} g={} reverse={}", age, p == null ? "-" : p.getX(), g == null ? "-" : g.getX(), reversed);
        if (p != null && g != null && !reversed && p.getX() >= 1 && p.getX() < 12 && g.getX() > 2036 && g.getX() < 2047) outbound = true;
        if (p != null && g != null && outbound && reversed && p.getX() > 2036 && p.getX() < 2045 && g.getX() > 3 && g.getX() < 15) motion = true;
        if (age == 165 || age == 285 || age == 480 || (frame == 8 && !logistics && age % 10 == 0)) {
            boolean ok = true;
            for (int x : new int[]{0,32}) for (int sign : new int[]{1,-1}) ok &= inspect(level,x,sign);
            if (FLOW) {
                RingWorldMod.LOGGER.info("[works] flow age={} initial={} current={}", age,
                        java.util.Arrays.toString(initialVolume), java.util.Arrays.toString(volume));
                ok &= age >= 285 && volume[0] == volume[2] && volume[1] == volume[3];
            }
            logistics = ok;
        }
    }
}
