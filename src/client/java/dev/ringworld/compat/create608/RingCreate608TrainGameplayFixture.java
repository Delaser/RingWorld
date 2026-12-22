package dev.ringworld.compat.create608;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsBlock;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import dev.ringworld.compat.create608.RingCreate608Selection;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.AtlasPregenerationClientState;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.world.AtlasPregenerationState;
import dev.ringworld.client.compat.Screenshot;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Drive a four-car locomotive, tender and coach consist across the periodic X seam. */
public final class RingCreate608TrainGameplayFixture {
    public static final String ENABLE_PROPERTY = "ringworld.createCompatTrainGameplay";
    private static final boolean ORBIT = Boolean.getBoolean("ringworld.trainCircuit");
    private static final boolean MEDIUM = RingCreate608Circuit.MEDIUM;
    private static final int LENGTH = RingCreate608Circuit.LENGTH;
    private static final int LAP_COUNT = MEDIUM ? 3 : 1;
    private static final boolean TORUS = Boolean.getBoolean("ringworld.torusTrain");
    private static final boolean NORTH_SOUTH = TORUS && Boolean.getBoolean("ringworld.torusZ");
    private static final int OFFSET = Integer.getInteger("ringworld.torusLane", 48);

    private static double along(net.minecraft.world.entity.Entity e) {
        return NORTH_SOUTH ? e.getZ() : e.getX();
    }

    private static double chart(RingGeometry ring, double coordinate, double reference) {
        return NORTH_SOUTH ? ring.nearestImageZ(coordinate, reference) : ring.nearestImageX(coordinate, reference);
    }

    private static BlockPos route(RingGeometry ring, int s, int side) {
        return NORTH_SOUTH ? new BlockPos(ring.wrapBlockX(Z - side), Y, ring.wrapBlockZ(s))
                : new BlockPos(ring.wrapBlockX(s), Y, ring.wrapBlockZ(Z + side));
    }

    private static final int Y = TORUS ? 148 : ORBIT ? 66 : 120;
    private static final int Z = TORUS ? OFFSET : ORBIT ? -12 : 0;
    private static final int STATION_TRACK_DX = -16;
    private static final int CARS = 4;
    private static final int SPACING = 14;
    private static final RingCreate608TrainGameplayFixture INSTANCE =
            new RingCreate608TrainGameplayFixture();

    private volatile boolean serverPending;
    private volatile String failure;
    private volatile Motion motion;
    private volatile boolean finished;
    private UUID trainId;
    private List<UUID> carriageEntityIds = List.of();
    private Train assembledTrain;
    private List<CarriageContraptionEntity> assembledEntities = List.of();
    private int controlsKey = 0;
    private volatile int transferred;
    private int stage;
    private int stageTicks;
    private long constructedAt;
    private int ticks;
    private boolean assembled;
    private long railPlacedAt;
    private boolean stationPlaced;
    private String pointFacts;

    private RingCreate608TrainGameplayFixture() { }

    public static RingCreate608TrainGameplayFixture instance() {
        return INSTANCE;
    }

    public boolean tick(Minecraft client) {
        if (!Boolean.getBoolean(ENABLE_PROPERTY)) return false;
        if (finished) return true;
        if (client.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) != 0.0F)
            return finish(client, false, "profile must be muted");
        client.options.pauseOnLostFocus = false;
        if (client.screen instanceof PauseScreen) client.setScreen(null);
        if (++ticks > (MEDIUM ? 150000 : ORBIT ? 7600 : 4800)) return finish(client, false,
                "timeout stage=" + stage + (pointFacts == null ? "" : " " + pointFacts));
        if (failure != null) return finish(client, false, failure);
        if (TORUS && ticks % 200 == 0)
            RingWorldMod.LOGGER.info("[torus-progress] stage={} pending={} ticks={}", stage, serverPending, ticks);
        if (client.level == null || client.player == null
                || client.getSingleplayerServer() == null
                || ClientRingState.terrainGeometry() == null) return true;
        if (Boolean.getBoolean("ringworld.reviewWorks")) return FactoryCrossingReview.tick(client);
        try {
            switch (stage) {
                case 0 -> prepare(client);
                case 1 -> {
                    if (TORUS && Boolean.getBoolean("ringworld.torusStructures")) {
                        if (!serverPending && failure == null && client.screen == null && client.getOverlay() == null) {
                            int shot = settled / 65;
                            if (settled == 0) {
                                var ring = ClientRingState.terrainGeometry();
                                int x = (int) ring.nearestImageX(0, client.player.getX());
                                int z = (int) ring.nearestImageZ(0, client.player.getZ());
                                int present = 0;
                                int[] bone = new int[4];
                                for (var p : BlockPos.betweenClosed(x - 5, 216, z - 5, x + 5, 229, z + 5)) {
                                    if (!client.level.getBlockState(p).is(Blocks.BONE_BLOCK)) continue;
                                    int quadrant = (p.getX() >= x ? 2 : 0) + (p.getZ() >= z ? 1 : 0);
                                    present |= 1 << quadrant;
                                    bone[quadrant]++;
                                }
                                if (stageTicks % 40 == 0 || present == 15)
                                    RingWorldMod.LOGGER.info("[torus-structure] client origin={},{} bones={}",
                                            x, z, java.util.Arrays.toString(bone));
                                if (present != 15) {
                                    if (stageTicks > 1000)
                                        throw new IllegalStateException("Missing client quadrants " + present);
                                    break;
                                }
                            }
                            if (shot == 4) return finish(client, true, "structure placement complete");
                            frameTrain(client, 13, -35.5, shot * 26 + 5, 135, 23);
                            if (++settled % 65 == 0) capture(client, "structure-" + shot);
                        }
                    } else assemble(client);
                }
                case 2 -> proveVisible(client);
                case 3 -> drive(client, true);
                case 4 -> drive(client, false);
                case 5 -> service(client);
                case 6 -> {
                    // Show both ends of each belt and the tank without moving the observer's chart.
                    frameTrain(client, 5, 15.5 - Z, 145 - Y, 45, 39);
                    if (stageTicks > 60 && !serverPending) {
                        runServer(client, "factory verification", world -> {
                            RingCreate608FactoryFixture.verify(world);
                            RingCreate608FactoryFixture.power(world);
                        });
                        advance(7);
                    }
                }
                case 7 -> {
                    if (stageTicks > 240) throw new IllegalStateException("Belt transfer timeout " + transferred);
                    if (!serverPending && failure == null) {
                        if (transferred == 7) {
                            RingCreate608FactoryFixture.clientCheck(client.level,client.player.getBlockX());
                            capture(client, "ringworld-factory-transfer");
                            client.setCameraEntity(client.player);
                            client.options.hideGui = false;
                            return finish(client, true, "factory seam verified");
                        }
                        runServer(client,"transfer",world ->
                                transferred = RingCreate608FactoryFixture.transferred(world,transferred));
                    }
                }
                default -> { return finish(client, false, "invalid stage=" + stage); }
            }
        } catch (Throwable caught) {
            return finish(client, false, "fixture failure: " + caught);
        }
        stageTicks++;
        return true;
    }

    private void prepare(Minecraft client) {
        if (stageTicks < 30 || serverPending) return;
        if (TORUS) {
            if (!ClientRingState.terrainGeometry().toroidal()
                    || client.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) != 0.0F
                    || !client.getSingleplayerServer().getWorldData().getLevelName().equals("Disposable Torus Railway"))
                throw new IllegalStateException("Expected muted disposable Nether railway");
        } else {
        var atlas = ClientRingState.terrainAtlas();
        var status = AtlasPregenerationClientState.status().orElse(null);
        if (atlas == null || !atlas.isComplete() || status == null
                || status.progress().state() != AtlasPregenerationState.COMPLETE
                || !RingSurfaceTextureRenderer.captureReady()) {
            if (stageTicks % 200 == 0)
                RingWorldMod.LOGGER.info("[service] waiting for Atlas {}/{} state={}",
                        atlas == null ? 0 : atlas.presentCount(), atlas == null ? 0 : atlas.cellCount(),
                        status == null ? "-" : status.progress().state());
            return;
        }
        if (MEDIUM && Boolean.getBoolean("ringworld.surveyOnly")) {
            finish(client,true,"Medium Atlas complete");
            return;
        }
        if (Boolean.getBoolean("ringworld.factorySeam")) {
            if (stage == 0) {
                runServer(client, "factory placement", RingCreate608FactoryFixture::place);
                advance(6);
            }
            return;
        }
        if (ORBIT) RingWorldMod.LOGGER.info("[orbit] render distance selected={} effective={}",
                client.options.renderDistance().get(), client.options.getEffectiveRenderDistance());
        RingWorldMod.LOGGER.info("[service] complete Atlas {}/{} state=COMPLETE captureReady=true",
                atlas.presentCount(), atlas.cellCount());
        if (ORBIT) {
            // Reserve room for the detached camera and prefetch margin without changing the lens.
            client.level.getChunkSource().updateViewRadius(client.options.getEffectiveRenderDistance()
                    + dev.ringworld.world.RingFilmWindow.MARGIN);
        }
        }
        runServer(client, "prepare", level -> {
            RingGeometry geometry = RingWorldServer.geometryFor(level);
            if (TORUS && Boolean.getBoolean("ringworld.torusStructures")) {
                dev.ringworld.server.RingTorusPlacementReview.verify(level);
                for (var player : level.players()) player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.NIGHT_VISION, 2400, 0, false, false));
                return;
            }
            level.setDayTime(6_000L);
            level.setWeatherParameters(0, 0, false, false);
            BlockState track = BuiltInRegistries.BLOCK.get(id("track"))
                    .defaultBlockState().setValue(TrackBlock.SHAPE, NORTH_SOUTH ? TrackShape.ZO : TrackShape.XO);
            if (ORBIT) {
                if (geometry.circumferenceBlocks() != LENGTH || geometry.widthBlocks() != (MEDIUM ? 256 : 128)
                        || !TIMETABLE || !level.getServer().getWorldData().getLevelName().contains(MEDIUM ? "Disposable Medium Circuit" : "Optional Visual Smoke"))
                    throw new IllegalStateException("Circuit requires matching disposable course");
                RingCreate608Circuit.lockDay(level);
                for (int x=0; x<LENGTH; x+=16) {
                    for (int z = geometry.minChunkZ(); z <= geometry.maxChunkZ(); z++)
                        level.setChunkForced(x / 16, z, true);
                }
                dev.ringworld.world.RingFilmWindow.start(level);
                RingCreate608Circuit.shoreline(level, track, Y);
                constructedAt = level.getGameTime();
                RingWorldMod.LOGGER.info("[orbit] completed railway construction");
            } else for (int dx = -120; dx <= 120; dx++) {
                BlockPos pos = route(geometry, dx, 0);
                level.setChunkForced(new ChunkPos(pos).x, new ChunkPos(pos).z, true);
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos deck = route(geometry, dx, dz).below();
                    level.setBlockAndUpdate(deck, (dx == 0 ? Blocks.GOLD_BLOCK
                            : Math.abs(dz) == 2 ? Blocks.POLISHED_ANDESITE : Blocks.STONE_BRICKS).defaultBlockState());
                    int span = Math.abs(Math.floorMod(dx + 8, 16) - 8);
                    int depth = TORUS ? 2 : span <= 1 ? 78 : Math.max(1, 6 - span);
                    for (int dy = 1; dy <= depth; dy++)
                        level.setBlock(deck.below(dy),
                                (dx == 0 ? Blocks.YELLOW_CONCRETE : Blocks.DEEPSLATE_BRICKS).defaultBlockState(), 2);
                }
                level.setBlockAndUpdate(pos, track);
            }
            if (TORUS && OFFSET == 0) {
                for (int across = -32; across <= 32; across++) {
                    BlockPos cross = route(geometry, 0, across);
                    level.setBlockAndUpdate(cross.below(), Blocks.GOLD_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(cross, track.setValue(TrackBlock.SHAPE,
                            across == 0 ? TrackShape.CR_O : NORTH_SOUTH ? TrackShape.XO : TrackShape.ZO));
                }
                RingWorldMod.LOGGER.info("[torus-cross] CR_O placed at {} axis={}",
                        route(geometry, 0, 0), NORTH_SOUTH ? "Z" : "X");
            }
            BlockPos stationPos = route(geometry, STATION_TRACK_DX, 3);
            BlockPos trackPos = route(geometry, STATION_TRACK_DX, 0);
            level.setBlockAndUpdate(stationPos.below(), Blocks.WHITE_CONCRETE.defaultBlockState());
            level.setBlockAndUpdate(stationPos, Blocks.AIR.defaultBlockState());
            ServerPlayer player = level.players().get(0);
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.getInventory().selected = 0;
            player.getInventory().setItem(0,
                    new ItemStack(BuiltInRegistries.ITEM.get(id("track_station"))));
            player.containerMenu.broadcastChanges();
            railPlacedAt = level.getGameTime();
            player.teleportTo(trackPos.getX() + .5, Y + 2.0, trackPos.getZ() + 1.5);
        });
        advance(1);
    }

    private void assemble(Minecraft client) {
        if (serverPending || stageTicks < 60) return;
        if (assembled) { advance(2); return; }
        runServer(client, "assemble", level -> {
            if (TORUS && stageTicks > 500 && !assembled)
                throw new IllegalStateException("Assembly timeout " + stationPlaced);
            if (TORUS && !stationPlaced) {
                long elapsed = level.getGameTime() - railPlacedAt;
                BlockPos owner = route(RingWorldServer.geometryFor(level), STATION_TRACK_DX, 0);
                if (OFFSET == 0 && level.getBlockState(new BlockPos(0, Y, 0)).getValue(TrackBlock.SHAPE) != TrackShape.CR_O)
                    throw new IllegalStateException("Missing orthogonal crossing");
                if (elapsed < 30 || Create.RAILWAYS.trackNetworks.isEmpty()) {
                    if (elapsed > 180) throw new IllegalStateException("No rail graph at " + owner);
                    return;
                }
            }
            if (ORBIT && !stationPlaced) {
                long age = level.getGameTime() - constructedAt;
                int nodes = Create.RAILWAYS.trackNetworks.values().stream().mapToInt(g -> g.getNodes().size()).sum();
                if (age % 20 == 0) RingWorldMod.LOGGER.info("[orbit] age={} nodes={}", age, nodes);
                if (age < 140 || nodes < (MEDIUM ? 1024 : 130)) {
                    if (age > (MEDIUM ? 1800 : 360)) throw new IllegalStateException("Incomplete rail graph, nodes=" + nodes);
                    return;
                }
            }
            if (!Create.RAILWAYS.trains.isEmpty()) {
                Train train = Create.RAILWAYS.trains.values().iterator().next();
                if (!carriageEntitiesReady(level, train)) {
                    if (stageTicks > 400)
                        throw new IllegalStateException(
                                "native carriage entities did not resolve within 400 client ticks");
                    return;
                }
                List<CarriageContraptionEntity> entities = ownedEntities(level, train);
                CarriageContraptionEntity entity = entities.get(0);
                trainId = train.id;
                carriageEntityIds = entities.stream()
                        .map(CarriageContraptionEntity::getUUID).toList();
                assembledTrain = train;
                assembledEntities = entities;
                if (train.carriages.stream().anyMatch(carriage -> !carriage.isOnTwoBogeys()))
                    throw new IllegalStateException("Every car needs two bogeys");
                if (!TIMETABLE) selectSeamwardControl(level, train, entity);
                ServerPlayer player = level.players().get(0);
                player.getInventory().setItem(0, ItemStack.EMPTY);
                player.containerMenu.broadcastChanges();
                if (entity.getContraption().getSeats().size() != 1)
                    throw new IllegalStateException("Driver seat missing");
                if (player.getVehicle() != entity) entity.addSittingPassenger(player, 0);
                RingWorldMod.LOGGER.info("[create-train-gameplay] assembled train={} bogeys={} blocks={} ids={}",
                        trainId, train.carriages.stream().map(c -> c.isOnTwoBogeys()).toList(),
                        entities.stream().map(e -> e.getContraption().getBlocks().size()).toList(), carriageEntityIds);
                if (ORBIT) {
                    for (int car = 0; car < entities.size(); car++) {
                        int lights = 0;
                        for (var block : entities.get(car).getContraption().getBlocks().values()) {
                            if (block.state().is(Blocks.IRON_BARS))
                                throw new IllegalStateException("Signal post attached to car " + car);
                            if (block.state().is(Blocks.OCHRE_FROGLIGHT)) lights++;
                        }
                        if (lights != (car == 0 ? 1 : car == 1 ? 0 : 3))
                            throw new IllegalStateException("Unexpected lamp count on car " + car + ": " + lights);
                        RingWorldMod.LOGGER.info("[orbit] car={} lights={} post=false", car, lights);
                    }
                }
                assembled = true;
                return;
            }
            RingGeometry geometry = RingWorldServer.geometryFor(level);
            BlockPos trackOwner = route(geometry, STATION_TRACK_DX, 0);
            BlockPos stationOwner = route(geometry, STATION_TRACK_DX, 3);
            if (!stationPlaced) {
                ServerPlayer player = level.players().get(0);
                ItemStack stack = player.getMainHandItem();
                if (!(stack.getItem() instanceof TrackTargetingBlockItem item))
                    throw new IllegalStateException("server player is not holding station item");
                BlockState trackState = level.getBlockState(trackOwner);
                ITrackBlock nativeTrack = (ITrackBlock) trackState.getBlock();
                Vec3 nativeAxis = nativeTrack.getTrackAxes(
                        level, trackOwner, trackState).get(0).normalize();
                double longitudinal = NORTH_SOUTH ? trackOwner.getZ() : trackOwner.getX();
                double seamImage = chart(geometry, 0, longitudinal);
                Vec3 towardSeam = (NORTH_SOUTH ? nativeAxis.z : nativeAxis.x) * (seamImage - longitudinal) >= 0
                        ? nativeAxis : nativeAxis.scale(-1);
                float yaw = (float) Math.toDegrees(
                        Math.atan2(-towardSeam.x, towardSeam.z));
                player.setYRot(yaw);
                player.setYHeadRot(yaw);
                player.setXRot(0.0F);
                InteractionResult first = item.useOn(new UseOnContext(
                        player, InteractionHand.MAIN_HAND, hit(trackOwner)));
                if (!first.consumesAction())
                    throw new IllegalStateException(
                            "native server station track click failed: " + first);
                BlockPos selected = RingCreate608Selection.owner(stack);
                if (!trackOwner.equals(selected))
                    throw new IllegalStateException(
                            "native server station selection missing/noncanonical: " + selected);
                InteractionResult second = item.useOn(new UseOnContext(
                        player, InteractionHand.MAIN_HAND, hit(stationOwner.below())));
                if (!second.consumesAction())
                    throw new IllegalStateException(
                            "native server station placement failed: " + second);
                if (level.getBlockEntity(stationOwner) == null)
                    throw new IllegalStateException(
                            "native station placement created no block entity");
                BlockEntity station = level.getBlockEntity(stationOwner);
                Direction assemblyDirection = (Direction) invoke(
                        station, "getAssemblyDirection");
                TrackTargetingBehaviour<?> targeting = BlockEntityBehaviour.get(
                        station, TrackTargetingBehaviour.TYPE);
                BlockPos upNormal = BlockPos.containing(targeting.getTrack().getUpNormal(
                        level, trackOwner, targeting.getTrackBlockState()));
                BlockPos nativeSearchAnchor = trackOwner.offset(upNormal)
                        .relative(assemblyDirection);
                BlockPos bogeyPos = trackOwner.relative(assemblyDirection).offset(upNormal);
                if (!nativeSearchAnchor.equals(bogeyPos))
                    throw new IllegalStateException("carriage search anchor mismatch: native="
                            + nativeSearchAnchor + " bogey=" + bogeyPos);
                BlockState bogey = BuiltInRegistries.BLOCK.get(id("small_bogey")).defaultBlockState();
                if (NORTH_SOUTH) bogey = bogey.setValue(
                        net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS,
                        Direction.Axis.Z);
                for (int car = 0; car < CARS; car++) {
                    BlockPos front = bogeyPos.relative(assemblyDirection, SPACING * car);
                    level.setBlockAndUpdate(front, bogey);
                    level.setBlockAndUpdate(front.relative(assemblyDirection, 7), bogey);
                    buildCarriageBody(level, front, assemblyDirection, car);
                }
                if (TIMETABLE) placeStops(level, player, geometry);
                stationPlaced = true;
                return;
            }
            BlockEntity station = level.getBlockEntity(stationOwner);
            if (station == null || !station.getClass().getName().equals(
                    "com.simibubi.create.content.trains.station.StationBlockEntity")) return;
            TrackTargetingBehaviour<?> targeting = BlockEntityBehaviour.get(
                    station, TrackTargetingBehaviour.TYPE);
            if (targeting == null || targeting.getEdgePoint() == null) return;
            ServerPlayer player = level.players().get(0);
            if (!(Boolean) invoke(station, "isAssembling")
                    && !(Boolean) invoke(station, "enterAssemblyMode",
                            new Class<?>[] {ServerPlayer.class}, player))
                throw new IllegalStateException("station refused assembly mode");
            invoke(station, "assemble", new Class<?>[] {UUID.class}, player.getUUID());
        });

    }

    private static BlockHitResult hit(BlockPos position) {
        return new BlockHitResult(
                Vec3.atCenterOf(position), Direction.UP, position, false);
    }

    private ArmorStand tripod;
    private int frame;
    private int settled;
    private int previousLoaded;
    private int warmTicks;
    private int recordedStarts;
    private int sampleCount;
    private int meshMisses;
    private int windowMisses;

    private boolean bufferResident(Minecraft client) {
        var geometry = ClientRingState.terrainGeometry();
        int center = client.player.chunkPosition().x;
        int guard = client.options.getEffectiveRenderDistance() + 4;
        for (int x = center - guard; x <= center + guard; x++) {
            for (int z = geometry.minChunkZ(); z <= geometry.maxChunkZ(); z++) {
                if (client.level.getChunkSource().getChunk(x, z,
                        net.minecraft.world.level.chunk.ChunkStatus.FULL, false) == null) return false;
            }
        }
        return true;
    }

    private boolean readyAroundCamera(Minecraft client) {
        return client.levelRenderer instanceof dev.ringworld.client.render.RingDrawableSectionView view
                && view.ringworld$hasCompiledSectionsInsideProxyHole(ClientRingState.terrainGeometry(),
                client.gameRenderer.getMainCamera().getPosition(), client.options.getEffectiveRenderDistance(),
                (client.options.getEffectiveRenderDistance() - 3) * 16.0);
    }
    private boolean straddled;

    private void frameTrain(Minecraft client, double x, double z, double height, float yaw, float pitch) {
        if (tripod == null) {
            tripod = new ArmorStand(client.level, 0, 0, 0);
            tripod.setInvisible(true);
        }
        double s = chart(ClientRingState.terrainGeometry(), x, along(client.player));
        if (NORTH_SOUTH) yaw += 90;
        tripod.moveTo(NORTH_SOUTH ? Z + .5 - z : s, Y + height, NORTH_SOUTH ? s : Z + .5 + z, yaw, pitch);
        tripod.setYHeadRot(yaw);
        tripod.yHeadRotO = yaw;
        tripod.setOldPosAndRot();
        if (client.getCameraEntity() != tripod) client.setCameraEntity(tripod);
        client.options.hideGui = true;
    }

    private void proveVisible(Minecraft client) {
        if (serverPending || clientEntities(client).size() != CARS
                || (!TORUS && !RingSurfaceTextureRenderer.captureReady())) return;
        frameTrain(client, -28, 30, 7, 165, 6);
        if (ORBIT && settled == 0) {
            // Demand consecutive ready turns of the game clock, not a fixed delay.
            boolean ready = readyAroundCamera(client)
                    && RingSurfaceTextureRenderer.legacyStreamingWindowComplete()
                    && bufferResident(client);
            int loaded = client.level.getChunkSource().getLoadedChunksCount();
            warmTicks = ready && loaded == previousLoaded ? warmTicks + 1 : 0;
            previousLoaded = loaded;
            if (stageTicks % 100 == 0 || warmTicks == 60)
                RingWorldMod.LOGGER.info("[orbit] preflight ready={} stable={} loaded={} radius={}",
                        ready, warmTicks, client.level.getChunkSource().getLoadedChunksCount(),
                        client.options.getEffectiveRenderDistance());
            if (warmTicks < 60) return;
        }
        if (settled == 55) {
            var rider = client.player;
            RingWorldMod.LOGGER.info("[course] client={} mount={} cars={} camera={}", rider.position(),
                    rider.getVehicle(), clientEntities(client).stream().map(e -> e.position()).toList(), tripod.position());
            runServer(client, "seat check", level -> {
                var player = level.players().get(0);
                RingWorldMod.LOGGER.info("[course] server={} mount={} cars={}", player.position(),
                        player.getVehicle(), assembledEntities.stream().map(e -> e.position()).toList());
            });
        }
        if (++settled == 60) capture(client, "departure");
        if (settled >= 80) {
            settled = 0;
            advance(TIMETABLE ? 5 : 3);
        }
    }

    private static final boolean TIMETABLE = Boolean.getBoolean("ringworld.createCompatTimetable");
    private record Stop(int x, String name) {
        BlockPos track(RingGeometry ring) { if (TORUS) return route(ring, x, 0); return new BlockPos(ring.wrapBlockX(x), Y, MEDIUM ? (int)RingCreate608Circuit.shoreZ(x) : Z); }
        BlockPos platform(RingGeometry ring) { return TORUS ? route(ring, x, -4).above() : track(ring).north(ORBIT && this == RIDGE ? -4 : 4).above(); }
    }

    private static final Stop EAST = new Stop(84, "East Terminal");
    private static final Stop WEST = new Stop(-86, "West Terminal");
    private static final Stop SEAM = new Stop(10, "Seam Exchange");
    private static final Stop CENTRAL = new Stop(192, "Meridian Central");
    private static final Stop BAY = new Stop(MEDIUM ? 2240 : 704, "Copper Bay");
    private static final Stop RIDGE = new Stop(MEDIUM ? 4288 : 1216, "Azure Ridge");
    private static final Stop SUN = new Stop(MEDIUM ? 6336 : 1728, "Sunspire");
    private static final List<Stop> STOPS = MEDIUM ? List.of(CENTRAL, BAY, RIDGE, SUN,
            new Stop(8384,"North Quay"), new Stop(10432,"Juniper"),
            new Stop(12480,"Westhaven"), new Stop(14528,"Lighthouse")) : ORBIT ? List.of(CENTRAL, BAY, RIDGE, SUN) : List.of(EAST, WEST, SEAM);
    private static final List<Stop> SERVICE = timetable();

    private static List<Stop> timetable() {
        if (!ORBIT) return List.of(EAST, WEST, SEAM, EAST, WEST);
        var route = new ArrayList<Stop>();
        for (int i=0;i<LAP_COUNT;i++) route.addAll(STOPS);
        route.add(CENTRAL);
        return List.copyOf(route);
    }
    private volatile int arrivals;
    private long arrivedAt = -1;
    private long serviceStart;
    private volatile int leg;
    private volatile boolean complete;
    private boolean passedExchange;
    private boolean passedWest;
    private final double[] previousBogeyX = new double[CARS * 2];
    private boolean sampledBogeys;
    private int eastCrossings;
    private int westCrossings;

    private void observeBogeys(Train train, RingGeometry ring, long time) {
        for (int i = 0; i < previousBogeyX.length; i++) {
            var pair = train.carriages.get(i / 2).bogeys;
            var bogey = (i % 2 == 0) ? pair.getFirst() : pair.getSecond();
            var anchor = bogey.getAnchorPosition();
            if (anchor == null) throw new IllegalStateException("Missing bogey " + i);
            double x = chart(ring, NORTH_SOUTH ? anchor.z : anchor.x, 0);
            double before = previousBogeyX[i];
            if (!Double.isFinite(x) || (!ORBIT && Math.abs(x) > 125))
                throw new IllegalStateException("Bogey left the course " + i + " x=" + x);
            if (sampledBogeys && (!ORBIT || Math.abs(before) < 100) && (before < 0) != (x < 0)) {
                if (Math.abs(x - before) > 4)
                    throw new IllegalStateException("Discontinuous bogey " + i);
                if (x >= 0) eastCrossings |= 1 << i;
                else westCrossings |= 1 << i;
                RingWorldMod.LOGGER.info("[course] seam t={} bogey={} direction={} from={} to={}",
                        time, i, NORTH_SOUTH ? (x >= 0 ? "south" : "north") : (x >= 0 ? "east" : "west"), before, x);
            }
            previousBogeyX[i] = x;
        }
        sampledBogeys = true;
    }

    private double lastFront = -100;
    private int picture;
    private final dev.ringworld.client.chart.TrainRebaseProbe chartProbe =
            new dev.ringworld.client.chart.TrainRebaseProbe();
    private String view;
    private CarriageContraptionEntity subject;

    private static BlockEntity station(ServerLevel level, Stop stop) {
        return level.getBlockEntity(stop.platform(RingWorldServer.geometryFor(level)));
    }

    private static GlobalStation platform(ServerLevel level, Stop stop) {
        return (GlobalStation) invoke(station(level, stop), "getStation");
    }

    private static void placeStops(ServerLevel level, ServerPlayer player, RingGeometry ring) {
        for (Stop stop : STOPS) {
            BlockPos track = stop.track(ring);
            BlockPos platform = stop.platform(ring);
            if (ORBIT) RingCreate608Circuit.platform(level, track, STOPS.indexOf(stop));
            else for (int dx = -7; dx <= 7; dx++)
                for (int dz = -6; dz <= -3; dz++) {
                    BlockPos base = TORUS ? route(ring, stop.x() + dx, dz) : track.offset(dx, 0, dz);
                    level.setBlockAndUpdate(base, (dz == -3 ? Blocks.YELLOW_TERRACOTTA
                            : Blocks.SMOOTH_STONE).defaultBlockState());
                    if (dz == -6 && Math.abs(dx) == 6) {
                        for (int i = 1; i < 5; i++)
                            level.setBlockAndUpdate(base.above(i), Blocks.DARK_OAK_FENCE.defaultBlockState());
                        level.setBlockAndUpdate(base.above(5), Blocks.OCHRE_FROGLIGHT.defaultBlockState());
                    }
                }
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id("track_station")));
            player.getInventory().setItem(0, stack);
            player.setYRot((stop == WEST ? 90 : -90) + (NORTH_SOUTH ? 90 : 0));
            player.setYHeadRot(player.getYRot());
            var item = (TrackTargetingBlockItem) stack.getItem();
            if (!item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit(track))).consumesAction()
                    || !track.equals(RingCreate608Selection.owner(stack))
                    || !item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit(platform.below()))).consumesAction()
                    || station(level, stop) == null)
                throw new IllegalStateException("Could not place " + stop.name());
        }
    }

    private void beginService(ServerLevel level) {
        var yard = level.getBlockEntity(route(RingWorldServer.geometryFor(level), STATION_TRACK_DX, 3));
        if ((boolean) invoke(yard, "isAssembling")) invoke(yard, "exitAssemblyMode");
        invoke(yard, "updateName", new Class<?>[] {String.class}, "Engine Shed");
        for (Stop stop : STOPS) {
            var be = station(level, stop);
            if (platform(level, stop) == null || !(boolean) invoke(be, "updateName", new Class<?>[] {String.class}, stop.name())
                    || !stop.name().equals(platform(level, stop).name))
                throw new IllegalStateException("Unresolved station " + stop);
        }
        Train train = assembledTrain;
        if (ORBIT) RingCreate608Circuit.checkJunctions(train);
        if (!train.doubleEnded || !train.hasForwardConductor() || !train.hasBackwardConductor())
            throw new IllegalStateException("Missing controls/conductor " + train.doubleEnded + "/"
                    + train.hasForwardConductor() + "/" + train.hasBackwardConductor());
        Schedule schedule = new Schedule();
        schedule.cyclic = false;
        for (Stop stop : SERVICE) {
            var destination = new DestinationInstruction();
            destination.getData().putString("Text", stop.name());
            var wait = new ScheduledDelay();
            wait.getData().putInt("Value", 2);
            if (wait.totalWaitTicks() != 40 || !destination.getFilter().equals(stop.name()))
                throw new IllegalStateException("Invalid timetable");
            var entry = new ScheduleEntry();
            entry.instruction = destination;
            entry.conditions = List.of(List.of(wait));
            schedule.entries.add(entry);
        }
        train.runtime.setSchedule(schedule, false);
        serviceStart = level.getGameTime();
        RingWorldMod.LOGGER.info("[service] start {} train={} conductors=both", SERVICE, trainId);
    }

    private void service(Minecraft client) {
        if (complete) {
            client.setCameraEntity(client.player);
            chartProbe.verify();
            finish(client, true, ORBIT ? "full circuit completed" : "timetable completed with intermediate waypoint");
            return;
        }
        var visible = clientEntities(client);
        if (visible.size() != CARS) throw new IllegalStateException("Missing client carriage");
        var engine = visible.get(0);
        if (client.player.getVehicle() != engine || (ORBIT
                ? Math.abs(Math.hypot(along(client.player) - along(engine), client.player.getZ() - engine.getZ()) - 7) > 1
                : Math.abs(along(client.player) - along(engine) + 7) > 1))
            throw new IllegalStateException("Passenger detached " + client.player.getVehicle() + " rider " + client.player.position() + " train " + engine.position());
        for (int i = 1; i < CARS; i++)
            if (Math.abs(Math.hypot(along(engine) - along(visible.get(i)),
                    NORTH_SOUTH ? visible.get(i).getX() - engine.getX() : visible.get(i).getZ() - engine.getZ()) - SPACING * i) > 1.5)
                throw new IllegalStateException("Client spacing changed " + visible.stream().map(e -> e.position()).toList());
        chartProbe.observe(client, engine, NORTH_SOUTH);
        double front = along(engine);
        double centre = front - (SPACING * (CARS - 1) + 7) * .5;
        int section = leg;
        if (ORBIT) {
            orbitCamera(client,engine,front);
            if (picture % 40 == 0) RingCreate608Circuit.observeCurve(client.level, front, Y);
        } else if (section == 0 || section == 3) {
            follow(client, engine, centre);
        } else if (section == 1) {
            frameTrain(client, 2, 16, 2.4, 173, 0);
        } else if (section == 2) {
            frameTrain(client, 0, -25, 10, -15, 15);
        } else {
            follow(client, engine, centre);
        }
        view = "route" + section;
        subject = engine;
        runServer(client, "schedule", level -> {
            Train train = Create.RAILWAYS.trains.get(trainId);
            if (train != assembledTrain || train.derailed || !assembledEntities.equals(ownedEntities(level, train))
                    || level.players().get(0).getVehicle() != assembledEntities.get(0))
                throw new IllegalStateException("Train, carriage or rider changed");
            if (serviceStart == 0) beginService(level);
            RingGeometry ring = RingWorldServer.geometryFor(level);
            double x = chart(ring, along(assembledEntities.get(0)), ORBIT ? lastFront : 0);
            if (ORBIT && (train.speed < -.001 || level.getDayTime()!=6000 || level.isRaining()))
                throw new IllegalStateException("Unexpected reversal or daylight change");
            for (int i = 1; i < CARS; i++)
                if (Math.abs(Math.hypot(x - chart(ring, along(assembledEntities.get(i)), x),
                        NORTH_SOUTH ? assembledEntities.get(i).getX() - assembledEntities.get(0).getX() : assembledEntities.get(i).getZ() - assembledEntities.get(0).getZ()) - SPACING * i) > 1.5)
                    throw new IllegalStateException("Server spacing changed");
            var current = train.getCurrentStation();
            var target = train.navigation.destination;
            long time = level.getGameTime() - serviceStart;
            RingWorldMod.LOGGER.info("[service] t={} x={} v={} target={} station={} entry={} state={} remaining={}",
                    time, x, train.speed, target == null ? "-" : target.name,
                    current == null ? "-" : current.name, train.runtime.currentEntry, train.runtime.state,
                    train.navigation.distanceToDestination);
            if (!ORBIT && arrivals == 0 && lastFront < SEAM.x() && x >= SEAM.x()) {
                if (target != platform(level, EAST) || current != null || train.speed <= 0)
                    throw new IllegalStateException("Unexpected stop at intermediate waypoint");
                passedExchange = true;
                RingWorldMod.LOGGER.info("[service] through {} speed={}", SEAM.name(), train.speed);
            }
            if (!ORBIT && lastFront > SEAM.x() && x <= SEAM.x() && target == platform(level, WEST)) {
                if (current != null || train.speed >= 0)
                    throw new IllegalStateException("Unexpected stop during westbound passage");
                passedWest = true;
                RingWorldMod.LOGGER.info("[service] through {} speed={}", SEAM.name(), train.speed);
            }
            if (ORBIT) {
                if (arrivals > 0) observeBogeys(train, ring, time);
            } else observeBogeys(train, ring, time);
            lastFront = x;
            if (arrivedAt >= 0) {
                Stop stop = SERVICE.get(arrivals - 1);
                if (current != platform(level, stop) || Math.abs(train.speed) > .001
                        || train.runtime.completed) {
                    if (time - arrivedAt < 40) throw new IllegalStateException("Short stop at " + stop);
                    RingWorldMod.LOGGER.info("[service] dwell {} ticks={}", stop.name(), time - arrivedAt);
                    arrivedAt = -1;
                    leg = arrivals;
                }
            }
            if (arrivals < SERVICE.size() && arrivedAt < 0) {
                var stop = SERVICE.get(arrivals);
                var platform = platform(level, stop);
                if (current == platform && Math.abs(train.speed) < .001 && platform.getPresentTrain() == train) {
                    if (Math.abs((stop == WEST ? x - (CARS - 1) * SPACING - 7 : x) - stop.x() - (ORBIT ? arrivals / STOPS.size() * LENGTH : 0)) > 3)
                        throw new IllegalStateException("Incorrect station position " + x);
                    RingWorldMod.LOGGER.info("[service] arrival {} t={} x={} stop={}", arrivals, time, x, stop.name());
                    if (ORBIT && arrivals > 0 && stop == CENTRAL) {
                        if (eastCrossings != (1 << previousBogeyX.length) - 1 || westCrossings != 0)
                            throw new IllegalStateException("Incomplete lap crossing at " + arrivals);
                        RingWorldMod.LOGGER.info("[orbit] lap={} all eight bogeys crossed", arrivals / STOPS.size());
                        if (arrivals + 1 < SERVICE.size()) eastCrossings = 0;
                    }
                    arrivedAt = time;
                    arrivals++;
                }
            }
            if (train.runtime.completed) {
                int all = (1 << previousBogeyX.length) - 1;
                if (eastCrossings != all || (ORBIT ? westCrossings != 0 : (westCrossings != all || !passedWest)))
                    throw new IllegalStateException("Missing full seam or westbound waypoint crossing");
                if (arrivals != SERVICE.size() || (!ORBIT && !passedExchange) || arrivedAt != -1)
                    throw new IllegalStateException("Missing schedule events " + arrivals);
                complete = true;
            }
            if (time > (MEDIUM ? 85000 : ORBIT ? 5500 : 1800) || train.runtime.paused && !train.runtime.completed)
                throw new IllegalStateException("Schedule stalled");
        });
    }

    // Front position, unwrapped yaw, and camera elevation. Marker pairs were checked
    // against the source world's canopy, both station approaches and the finite rims.
    private static final int[][] CAMERA = {
        {192,139,14}, {338,172,10}, {460,216,25}, {566,270,18}, {660,267,13},
        {708,246,14}, {856,265,11}, {985,281,8}, {1110,286,11}, {1216,299,17},
        {1360,282,24}, {1480,393,34}, {1610,425,14}, {1730,479,14}, {1865,449,15},
        {1995,447,17}, {2130,448,18}, {2185,453,20}, {2240,499,14}
    };

    private void orbitCamera(Minecraft client, CarriageContraptionEntity engine, double front) {
        double x = front + .5;
        x -= LENGTH * Math.floor((x - 192) / LENGTH);
        int i = 1;
        while (!MEDIUM && x > CAMERA[i][0]) i++;
        int[] a = CAMERA[i - 1], b = CAMERA[i];
        double t = (x - a[0]) / (b[0] - a[0]);
        t = t * t * (3 - 2 * t);
        double bearing = Math.toRadians(MEDIUM ? RingMediumRoute.angle(x) : a[1] + t * (b[1] - a[1]));
        double range = 43;
        double height = MEDIUM ? RingCreate608Circuit.cameraHeight(x) : a[2] + t * (b[2] - a[2]);
        double pitch = Math.toDegrees(Math.atan2(height - 1, range)) - 7 + 4 * Math.abs(Math.sin(bearing));
        Vec3 prior = tripod.position();
        float oldYaw = tripod.getYRot(), oldPitch = tripod.getXRot();
        frameTrain(client, front - 24.5 + range*Math.sin(bearing),
                RingCreate608Circuit.shoreZ(front - 24.5) - Z - range*Math.cos(bearing), height, (float)Math.toDegrees(bearing), (float)pitch);
        if (subject == engine && prior.distanceToSqr(tripod.position()) < 36) {
            tripod.xOld = tripod.xo = prior.x;
            tripod.yOld = tripod.yo = prior.y;
            tripod.zOld = tripod.zo = prior.z;
            tripod.yRotO = tripod.yHeadRotO = tripod.getYRot()
                    + net.minecraft.util.Mth.wrapDegrees(oldYaw - tripod.getYRot());
            tripod.xRotO = oldPitch;
        }
    }

    private void follow(Minecraft client, CarriageContraptionEntity engine, double centre) {
        frameTrain(client, centre + 13, 30, 7, 165, 6);
        if (NORTH_SOUTH) tripod.zOld = tripod.zo = tripod.getZ() + engine.zo - engine.getZ();
        else tripod.xOld = tripod.xo = tripod.getX() + (engine.xo - engine.getX());
    }

    private final RingCircuitCapture movie = new RingCircuitCapture();

    private final dev.ringworld.client.RingFrameTimes times = TORUS
            ? new dev.ringworld.client.RingFrameTimes() : null;

    public void captureRenderedFrame(Minecraft client) {
        if (times != null && view != null && !finished && client.getCameraEntity() == tripod && subject != null)
            times.frame();
        if (!ORBIT || !Boolean.getBoolean("ringworld.loopRecord") || finished
                || arrivals == 0 || subject == null || client.getCameraEntity() != tripod) return;
        try {
            if (MEDIUM && arrivals > recordedStarts) {
                recordedStarts = arrivals;
                if ((recordedStarts-1) % STOPS.size() == 0) {
                    int marker = (recordedStarts-1) / STOPS.size();
                    java.nio.file.Files.writeString(client.gameDirectory.toPath().resolve("meridian-" + marker + ".txt"),
                            Integer.toString(movie.frames()), java.nio.file.StandardOpenOption.CREATE_NEW);
                    RingWorldMod.LOGGER.info("[orbit] marker={} frame={} unbuilt={} incomplete={}",
                            marker,movie.frames(),meshMisses,windowMisses);
                }
            }
            sampleCount++;
            if (!readyAroundCamera(client)) meshMisses++;
            if (!RingSurfaceTextureRenderer.legacyStreamingWindowComplete()) windowMisses++;
            if (sampleCount % 1200 == 0)
                RingWorldMod.LOGGER.info("[orbit] draws={} unbuilt={} incomplete={}",sampleCount,meshMisses,windowMisses);
            movie.render(client.getMainRenderTarget(), subject.tickCount + client.getFrameTime());
        } catch (java.io.IOException fault) {
            failure = "Loop recorder: " + fault;
        }
    }

    public void afterRender(Minecraft client) {
        if (view == null || finished || client.getCameraEntity() != tripod || subject == null) return;
        float partial = client.getFrameTime();
        double x = NORTH_SOUTH ? subject.getPosition(partial).z : subject.getPosition(partial).x;
        if (!TORUS) RingWorldMod.LOGGER.info("[rail-frame] id={} view={} ns={} partial={} x={} camera={} old={} now={} tick={} data={}",
                picture, view, System.nanoTime(), partial, x, NORTH_SOUTH ? client.gameRenderer.getMainCamera().getPosition().z : client.gameRenderer.getMainCamera().getPosition().x,
                NORTH_SOUTH ? subject.zo : subject.xo, along(subject), subject.tickCount, System.identityHashCode(subject.getCarriageData()));
        boolean filming = Boolean.getBoolean("ringworld.trainFilm") && (view.equals("route0") || view.equals("route4"));
        if (TORUS ? picture % 80 == 0 : (ORBIT ? picture % (MEDIUM ? 1800 : 320) == 0 : (filming || picture % 12 == 0)))
            capture(client, view + "-" + String.format(java.util.Locale.ROOT, "%05d", picture));
        picture++;
    }


    private void drive(Minecraft client, boolean forward) {
        if (serverPending) return;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Motion observed = motion;
        if (observed != null) {
            List<Double> xs = observed.carriageXs();
            double front = geometry.nearestImageX(xs.get(0), 0);
            double rear = geometry.nearestImageX(xs.get(xs.size() - 1), 0);
            List<CarriageContraptionEntity> visible = clientEntities(client);
            if (visible.size() != CARS)
                throw new IllegalStateException("carriage missing from client");
            if (front > 1 && rear < -1) straddled = true;
            boolean cleared = forward ? rear > 13 : front < -10;
            if (cleared && !straddled)
                throw new IllegalStateException("no observation spanning the seam");
            if (cleared && Math.abs(observed.speed()) < .002) {
                if (++settled == 8) capture(client, forward ? "far-bank" : "return");
                if (settled >= 20) {
                    RingWorldMod.LOGGER.info("[create-train-gameplay] crossing PASS forward={} x={} ids={} passenger=true",
                            forward, xs, carriageEntityIds);
                    if (forward) {
                        advance(4);
                        settled = 0;
                        straddled = false;
                    } else {
                        client.setCameraEntity(client.player);
                        finish(client, true, "all cars crossed and returned");
                    }
                    return;
                }
            }
            CarriageContraptionEntity engine = visible.get(0);
            if (client.player.getVehicle() != engine || (ORBIT
                ? Math.abs(Math.hypot(client.player.getX() - engine.getX(), client.player.getZ() - engine.getZ()) - 7) > 1
                : Math.abs(client.player.getX() - engine.getX() + 7) > 1))
                throw new IllegalStateException("Driver lost the cab on the client");
            for (int i = 0; i < CARS; i++) {
                double x = visible.get(i).getX();
                if (Math.abs(engine.getX() - x - i * SPACING) > 1.5
                        || Math.abs(geometry.nearestImageX(xs.get(i), x) - x) > 5)
                    throw new IllegalStateException("Client lost the moving train at car " + i);
            }
            double centre = engine.getX() - (SPACING * (CARS - 1) + 7) * .5;
            if (forward) follow(client, engine, centre);
            else frameTrain(client, 2, 16, 2.4, 173, 0);
            capture(client, "pass-" + (forward ? "east-" : "west-")
                    + String.format(java.util.Locale.ROOT, "%04d", frame++));
            RingWorldMod.LOGGER.info("[create-train-gameplay] frame={} x={} speed={} driverX={} clientCars={} mounted=true",
                    frame - 1, xs, observed.speed(), client.player.getX(),
                    visible.stream().map(CarriageContraptionEntity::getX).toList());
        }
        runServer(client, "drive", level -> {
            Train train = Create.RAILWAYS.trains.get(trainId);
            if (train != assembledTrain || train.derailed)
                throw new IllegalStateException("lost train or derailed");
            List<CarriageContraptionEntity> entities = ownedEntities(level, train);
            if (!entities.equals(assembledEntities) || entities.stream().anyMatch(e -> e.isRemoved()))
                throw new IllegalStateException("carriage identities changed");
            ServerPlayer driver = level.players().get(0);
            CarriageContraptionEntity engine = entities.get(0);
            if (driver.getVehicle() != engine) throw new IllegalStateException("lost driver");
            RingGeometry ring = RingWorldServer.geometryFor(level);
            double front = ring.nearestImageX(engine.getX(), 0);
            double rear = ring.nearestImageX(entities.get(entities.size() - 1).getX(), 0);
            for (int i = 1; i < CARS; i++) {
                double x = ring.nearestImageX(entities.get(i).getX(), front);
                if (Math.abs(front - x - i * SPACING) > 1.5)
                    throw new IllegalStateException("carriage spacing changed at car " + i + " " + front + " " + x);
            }
            int key = forward ? controlsKey : 1 - controlsKey;
            boolean coast = (forward ? rear > 13 : front < -10)
                    || Math.abs(train.speed) > .52;
            if (!engine.control(controls(engine), coast ? List.of() : List.of(key), driver))
                throw new IllegalStateException("native controls rejected at " + front);
            motion = new Motion(train.speed, entities.stream().map(CarriageContraptionEntity::getX).toList());
        });
    }


    private void selectSeamwardControl(
            ServerLevel level, Train train, CarriageContraptionEntity entity) {
        TravellingPoint point = train.carriages.get(0).getLeadingPoint();
        if (point == null || point.edge == null || point.node1 == null || point.node2 == null)
            throw new IllegalStateException("native leading travelling point is incomplete");
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        Vec3 position = point.getPosition(train.graph);
        Vec3 ahead = point.getPositionWithOffset(train.graph, .25, false);
        double aheadX = geometry.nearestImageX(ahead.x, position.x) - position.x;
        double seamX = geometry.nearestImageX(0, position.x) - position.x;
        if (Math.abs(aheadX) < 1.0e-6 || Math.abs(seamX) < 1.0e-6)
            throw new IllegalStateException("native travelling direction is indeterminate");
        int desiredSpeedSign = Math.signum(aheadX) == Math.signum(seamX) ? 1 : -1;
        BlockPos controlsPos = controls(entity);
        Direction controlsFacing = entity.getContraption().getBlocks().get(controlsPos)
                .state().getValue(ControlsBlock.FACING);
        boolean controlsReversed = controlsFacing
                != entity.getInitialOrientation().getCounterClockWise();
        controlsKey = desiredSpeedSign > 0
                ? (controlsReversed ? 1 : 0)
                : (controlsReversed ? 0 : 1);
        pointFacts = "leadingNode1=" + point.node1.getNetId()
                + " leadingNode2=" + point.node2.getNetId()
                + " edgeLength=" + point.edge.getLength()
                + " edgePosition=" + point.position
                + " pointX=" + position.x
                + " forwardDeltaX=" + aheadX
                + " seamDeltaX=" + seamX
                + " desiredSpeedSign=" + desiredSpeedSign
                + " controlsFacing=" + controlsFacing
                + " initialOrientation=" + entity.getInitialOrientation()
                + " controlKey=" + controlsKey;
        RingWorldMod.LOGGER.info("[create-train-gameplay] travelling-point {}", pointFacts);
    }

    private static void buildCarriageBody(ServerLevel level, BlockPos bogey,
                                          Direction axis, int car) {
        Direction side = axis.getClockWise();
        BlockPos floor = bogey.above();
        for (int length = -2; length <= 9; length++) {
            for (int width = -2; width <= 2; width++) {
                for (int layer = 0; layer <= 6; layer++) {
                    BlockState state = bodyBlock(car, length, width, layer, axis);
                    if (state == null) continue;
                    BlockPos pos = floor.relative(axis, length).relative(side, width).above(layer);
                    level.setBlockAndUpdate(pos, state);
                }
            }
        }
        // One glue volume per car. Both trucks belong to the same chassis.
        BlockPos corner = bogey.relative(axis, -2).relative(side, -2);
        BlockPos opposite = floor.relative(axis, 9).relative(side, 2).above(6);
        SuperGlueEntity connection = new SuperGlueEntity(level, SuperGlueEntity.span(corner, opposite));
        if (!level.addFreshEntity(connection))
            throw new IllegalStateException("Could not glue car " + car);
    }

    private static BlockState bodyBlock(int car, int x, int w, int h, Direction axis) {
        int side = Math.abs(w);
        boolean end = x == -2 || x == 9;
        if (h == 0) {
            if (side == 2) {
                if (car == 0 && x < 6) return Blocks.RED_NETHER_BRICK_SLAB.defaultBlockState();
                return null;
            }
            if (end) return Blocks.RED_CONCRETE.defaultBlockState();
            return Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        }
        if (car == 0) {
            if (x >= 5) {
                if (h == 5) return Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
                if (h > 5 || side > 1) return null;
                if (x == 6 && w == 0 && h == 1)
                    return BuiltInRegistries.BLOCK.get(id("controls")).defaultBlockState()
                            .setValue(ControlsBlock.FACING, axis);
                if (TIMETABLE && x == 8 && w == 0 && h == 1)
                    return BuiltInRegistries.BLOCK.get(id("controls")).defaultBlockState()
                            .setValue(ControlsBlock.FACING, axis.getOpposite());
                if (TIMETABLE && x == 7 && w == 0 && h == 1)
                    return BuiltInRegistries.BLOCK.get(id("blaze_burner")).defaultBlockState()
                            .setValue(BlazeBurnerBlock.HEAT_LEVEL, BlazeBurnerBlock.HeatLevel.SMOULDERING);
                if (x == 7 && w == (TIMETABLE ? 1 : 0) && h == 1)
                    return BuiltInRegistries.BLOCK.get(id("red_seat")).defaultBlockState();
                if (side == 0 && x > 5 && x < 9) return null;
                if (h == 4) return Blocks.YELLOW_TERRACOTTA.defaultBlockState();
                if (h >= 2 && x != 5 && x != 9) return Blocks.GLASS.defaultBlockState();
                if (h == 3 && w == 0) return Blocks.GLASS.defaultBlockState();
                return Blocks.CYAN_TERRACOTTA.defaultBlockState();
            }
            if (x == -2) {
                if (w == 0 && h == 2) return Blocks.OCHRE_FROGLIGHT.defaultBlockState();
                if (h == 1 && side == 1) return Blocks.RED_CONCRETE.defaultBlockState();
                return null;
            }
            if (h > 3) {
                if (side != 0) return null;
                if (x == 0) return (h == 6 ? Blocks.POLISHED_BLACKSTONE_SLAB
                        : h == 5 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_WALL)
                        .defaultBlockState();
                if (x == 3 && h == 4) return Blocks.GOLD_BLOCK.defaultBlockState();
                return null;
            }
            if (side > 1) return null;
            if (x == -1) return Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            if (side == 1 && h != 2) {
                return Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState()
                        .setValue(StairBlock.FACING, w > 0 ? axis.getCounterClockWise() : axis.getClockWise())
                        .setValue(StairBlock.HALF, h == 3 ? Half.BOTTOM : Half.TOP);
            }
            if (x == 1 || x == 4) return BuiltInRegistries.BLOCK.get(id("brass_casing")).defaultBlockState();
            return Blocks.DEEPSLATE_TILES.defaultBlockState();
        }
        if (side > 1) return null;
        if (car == 1) {
            if (h == 1 || h == 2) {
                if (h == 2 && side == 1 && (x == 3 || x == 4))
                    return BuiltInRegistries.BLOCK.get(id("brass_casing")).defaultBlockState();
                if (end || x == 0 || x == 7) return Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                return Blocks.CYAN_TERRACOTTA.defaultBlockState();
            }
            if (h == 3 && !end) return Blocks.COAL_BLOCK.defaultBlockState();
            if (h == 4 && side == 0 && x > 0 && x < 7) return Blocks.COAL_BLOCK.defaultBlockState();
            return null;
        }
        if (h == 4) return (side == 0 ? Blocks.POLISHED_DEEPSLATE
                : Blocks.POLISHED_DEEPSLATE_SLAB).defaultBlockState();
        if (h > 4) return null;
        if (side == 0 && !end) {
            if (h == 3 && (x == 0 || x == 4 || x == 8)) return Blocks.OCHRE_FROGLIGHT.defaultBlockState();
            return null;
        }
        if (h == 1) return Blocks.RED_TERRACOTTA.defaultBlockState();
        if (h == 3) return Blocks.SMOOTH_SANDSTONE.defaultBlockState();
        if (x == 0 || x == 6) return BuiltInRegistries.BLOCK.get(id("brass_casing")).defaultBlockState();
        if (end || x % 3 == 0) return Blocks.DARK_OAK_PLANKS.defaultBlockState();
        return Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
    }


    private static Object invoke(Object owner, String name) {
        return invoke(owner, name, new Class<?>[0]);
    }

    private static Object invoke(
            Object owner, String name, Class<?>[] parameters, Object... arguments) {
        try {
            return owner.getClass().getMethod(name, parameters).invoke(owner, arguments);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("native station operation failed", cause);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Create station ABI drift", failure);
        }
    }

    private static List<CarriageContraptionEntity> ownedEntities(
            ServerLevel level, Train train) {
        if (train.carriages.size() != CARS)
            throw new IllegalStateException(
                    "expected four native carriages, found " + train.carriages.size());
        return train.carriages.stream().map(carriage -> {
            if (carriage.train != train)
                throw new IllegalStateException("carriage is not owned by assembled train");
            var dimensional = carriage.getDimensionalIfPresent(level.dimension());
            if (dimensional == null)
                throw new IllegalStateException("carriage has no Overworld dimensional owner");
            CarriageContraptionEntity entity = dimensional.entity.get();
            if (entity == null || entity.getCarriage() != carriage)
                throw new IllegalStateException("dimensional owner has no carriage entity");
            return entity;
        }).toList();
    }

    private static boolean carriageEntitiesReady(ServerLevel level, Train train) {
        if (train.carriages.size() != CARS) return false;
        return train.carriages.stream().allMatch(carriage -> {
            var dimensional = carriage.getDimensionalIfPresent(level.dimension());
            if (dimensional == null) return false;
            CarriageContraptionEntity entity = dimensional.entity.get();
            return entity != null && !entity.isRemoved() && entity.getCarriage() == carriage;
        });
    }

    private List<CarriageContraptionEntity> clientEntities(Minecraft client) {
        if (carriageEntityIds.size() != CARS) return List.of();
        List<CarriageContraptionEntity> matches = new ArrayList<>(CARS);
        for (var candidate : client.level.entitiesForRendering()) {
            if (candidate instanceof CarriageContraptionEntity carriage
                    && carriageEntityIds.contains(carriage.getUUID())) {
                if (carriage.isRemoved()) return List.of();
                matches.add(carriage);
            }
        }
        matches.sort(java.util.Comparator.comparingInt(e -> carriageEntityIds.indexOf(e.getUUID())));
        return matches;
    }

    private static BlockPos controls(CarriageContraptionEntity entity) {
        return entity.getContraption().getBlocks().entrySet().stream()
                .filter(entry -> BuiltInRegistries.BLOCK.getKey(entry.getValue().state().getBlock())
                        .equals(id("controls")))
                .map(java.util.Map.Entry::getKey).findFirst()
                .orElseThrow(() -> new IllegalStateException("train controls missing"));
    }

    private void runServer(Minecraft client, String label,
            java.util.function.Consumer<ServerLevel> operation) {
        if (serverPending || finished) return;
        var server = client.getSingleplayerServer();
        if (server == null) return;
        serverPending = true;
        server.execute(() -> {
            try {
                ServerLevel level = TORUS ? server.getLevel(net.minecraft.world.level.Level.NETHER) : server.overworld();
                if (finished || level.players().isEmpty()) return;
                operation.accept(level);
            } catch (Throwable caught) {
                failure = label + ": " + caught;
                RingWorldMod.LOGGER.error("[create-train-gameplay] {} failed", label, caught);
            } finally {
                serverPending = false;
            }
        });
    }

    private static void capture(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), 1,
                message -> RingWorldMod.LOGGER.info(
                        "[create-train-gameplay] screenshot {} {}", name, message.getString()));
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("create", path);
    }

    private void advance(int next) {
        stage = next;
        stageTicks = 0;
    }

    private boolean finish(Minecraft client, boolean passed, String detail) {
        if (times != null) times.report();
        finished = true;
        try {
            if (ORBIT) {
                RingWorldMod.LOGGER.info("[orbit] final draws={} unbuilt={} incomplete={}",
                        sampleCount, meshMisses, windowMisses);
                dev.ringworld.world.RingFilmWindow.stop();
            }
            movie.close();
        } catch (java.io.IOException fault) {
            passed = false;
            detail = "Unable to finalize loop " + fault;
        }
        RingWorldMod.LOGGER.info("[create-train-gameplay] result={} {}", passed, detail);
        client.stop();
        return true;
    }

    private record Motion(double speed, List<Double> carriageXs) { }
}
