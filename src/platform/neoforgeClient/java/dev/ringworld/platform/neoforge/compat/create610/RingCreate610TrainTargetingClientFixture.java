package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.CreateClient;
import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.trains.entity.Navigation;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.graph.TrackGraphLocation;
import com.simibubi.create.content.trains.track.BezierTrackPointLocation;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlockOutline;
import com.simibubi.create.content.trains.track.TrackPlacement;
import com.simibubi.create.content.trains.track.TrackShape;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.compat.ClientWorldLifecycle;
import dev.ringworld.client.mixin.CreateWorldScreenInvoker;
import dev.ringworld.platform.neoforge.compat.create610.mixin.RingCreate610MixinPlugin;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Real client/server two-click station, signal, and observer placement across ring charts. */
public final class RingCreate610TrainTargetingClientFixture {
    public static final String ENABLE_PROPERTY =
            "ringworld.createCompatTrainTargetingClient";
    private static final String CURVED_ONLY_PROPERTY =
            "ringworld.createCompatTrainTargetingCurvedOnly";
    private static final String CURVED_START_PROPERTY =
            "ringworld.createCompatTrainTargetingCurveStart";
    private static final String WORLD_NAME = "RingWorld Create Train Targeting C3";
    private static final int Y = 120;
    private static final int TIMEOUT_TICKS = 15_000;
    private static final RingCreate610TrainTargetingClientFixture INSTANCE =
            new RingCreate610TrainTargetingClientFixture();

    private boolean worldScreenOpened;
    private boolean worldStarted;
    private volatile boolean serverPending;
    private volatile String failure;
    private volatile Verification verification;
    private volatile String selectionFailureSnapshot;
    private List<Cell> cells;
    private int cellIndex;
    private int stage;
    private int stageTicks;
    private int ticks;
    private int chartHop;
    private ItemStack previewBaseline;
    private volatile List<BlockPos> curveEndpoints;
    private volatile Boolean curveServerFirstCanonical;
    private volatile Boolean curveServerConnected;
    private volatile Boolean curveServerSelectionCleared;
    private volatile String curveServerConnectionSummary;
    private BlockPos curveCanonicalOwner;
    private BlockPos curveCanonicalTarget;
    private boolean curveFirstClicked;
    private boolean curveSecondApproachRequested;
    private boolean curveTargetApproachRequested;
    private boolean curveSecondClicked;
    private boolean curveSelectionSent;
    private volatile List<CurveCase> curveCases;
    private int curveCaseIndex;
    private volatile RingCreate610TrainGraphFixture.CurveProbeSnapshot durableCurveSnapshot;
    private volatile RingCreate610TrainGraphFixture.CurvePointInventory durablePointInventory;
    private volatile Verification durableReopenVerification;
    private volatile UUID verifiedServerPointId;
    private volatile RingCreate610TrainGraphFixture.CurvePointInventory verifiedPointInventory;
    private volatile RingCreate610TrainGraphFixture.CurvePointInventory overlapBefore;
    private volatile RingCreate610TrainGraphFixture.CurvePointInventory overlapAfter;
    private volatile String overlapDecision;
    private volatile Boolean overlapValidated;
    private boolean overlapSelectionSent;
    private volatile String targetFailureDiagnostics;
    private boolean reopenRequested;
    private boolean cleanupRequested;
    private volatile Boolean cleanupComplete;
    private boolean straightCleanupRequested;
    private volatile Boolean straightCleanupComplete;

    private RingCreate610TrainTargetingClientFixture() { }

    public static RingCreate610TrainTargetingClientFixture instance() {
        return INSTANCE;
    }

    public boolean startWorldIfEnabled(Minecraft client) {
        if (!Boolean.getBoolean(ENABLE_PROPERTY) || client.level != null || worldStarted)
            return false;
        if (!worldScreenOpened) {
            if (!(client.screen instanceof TitleScreen)) return true;
            CreateWorldScreen.openFresh(client, client.screen);
            worldScreenOpened = true;
            return true;
        }
        if (client.screen instanceof CreateWorldScreen screen) {
            WorldCreationUiState creator = screen.getUiState();
            creator.setName(WORLD_NAME);
            creator.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            creator.setAllowCommands(true);
            creator.setSeed("-2162056627494116761");
            ((CreateWorldScreenInvoker) screen).ringworld$createLevel();
            worldStarted = true;
        }
        return true;
    }

    public boolean tick(Minecraft client) {
        if (!Boolean.getBoolean(ENABLE_PROPERTY)) return false;
        if (startWorldIfEnabled(client)) return true;
        client.options.pauseOnLostFocus = false;
        if (client.screen instanceof PauseScreen) client.setScreen(null);
        if (stage >= 6 && ticks % 100 == 0) {
            RingWorldMod.LOGGER.info(
                    "[create-train-targeting-c3] curved diagnostic heartbeat stage={} stageTicks={} serverPending={} level={} player={} position={} case={} endpoints={} graphCount={}",
                    stage, stageTicks, serverPending, client.level != null,
                    client.player != null,
                    client.player == null ? null : client.player.position(),
                    curveCases == null || curveCaseIndex >= curveCases.size()
                            ? null : curveCases.get(curveCaseIndex),
                    curveEndpoints,
                    client.level == null ? -1 : CreateClient.RAILWAYS.trackNetworks.size());
        }
        if (++ticks > TIMEOUT_TICKS) return finish(client, false, "timeout stage=" + stage);
        if (failure != null) return finish(client, false, failure);
        if (stage == 14 && client.level == null && client.getSingleplayerServer() == null) {
            if (!ClientRingState.sessionCleared()
                    || !CreateClient.RAILWAYS.trackNetworks.isEmpty()) return true;
            if (!reopenRequested) {
                reopenRequested = true;
                client.createWorldOpenFlows().openWorld(WORLD_NAME,
                        () -> finish(client, false,
                                "durable curved targeting reopen cancelled"));
            }
            stageTicks++;
            return true;
        }
        if (client.level == null || client.player == null || client.gameMode == null
                || client.getSingleplayerServer() == null || ClientRingState.geometry() == null) {
            stageTicks++;
            return true;
        }
        try {
            switch (stage) {
                case 0 -> prepare(client);
                case 1 -> positionForCell(client);
                case 2 -> selectTrack(client);
                case 3 -> verifyPreview(client);
                case 4 -> placeTarget(client);
                case 5 -> verifyTarget(client);
                case 6 -> prepareCurveCase(client);
                case 7 -> selectCurveStart(client);
                case 8 -> connectCurveEnd(client);
                case 9 -> selectCurveSegment(client);
                case 10 -> verifyCurveSelection(client);
                case 11 -> placeCurveTarget(client);
                case 12 -> verifyCurveTarget(client);
                case 13 -> disconnectDurableCurve(client);
                case 14 -> verifyDurableCurve(client);
                case 15 -> cleanupCurveCase(client);
                case 16 -> cleanupStraightTargets(client);
                case 17 -> probeCurveOverlap(client);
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
        if (Boolean.getBoolean(CURVED_ONLY_PROPERTY)) {
            advance(6);
            return;
        }
        runServer(client, "prepare targeting cells", level -> {
            RingGeometry geometry = RingWorldServer.geometryFor(level);
            int circumference = geometry.circumferenceBlocks();
            cells = new ArrayList<>();
            addCells(cells, "station", "track_station", EdgePointType.STATION,
                    circumference, 120, 200, -120);
            addCells(cells, "signal", "track_signal", EdgePointType.SIGNAL,
                    circumference, 40, 160, -80);
            addCells(cells, "observer", "track_observer", EdgePointType.OBSERVER,
                    circumference, -40, 80, -160);
            Set<ChunkPos> forced = new HashSet<>();
            BlockState track = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                            ResourceLocation.fromNamespaceAndPath("create", "track"))
                    .defaultBlockState()
                    .setValue(TrackBlock.SHAPE, TrackShape.XO);
            for (Cell cell : cells) {
                for (int dx = -12; dx <= 12; dx++) {
                    BlockPos owner = canonical(geometry, cell.selected.offset(dx, 0, 0));
                    ChunkPos chunk = new ChunkPos(owner);
                    if (forced.add(chunk)) level.setChunkForced(chunk.x, chunk.z, true);
                    level.setBlockAndUpdate(owner.below(), Blocks.WHITE_CONCRETE.defaultBlockState());
                    level.setBlockAndUpdate(owner, track);
                }
                BlockPos stationOwner = canonical(geometry, cell.station);
                ChunkPos chunk = new ChunkPos(stationOwner);
                if (forced.add(chunk)) level.setChunkForced(chunk.x, chunk.z, true);
                level.setBlockAndUpdate(stationOwner.below(), Blocks.WHITE_CONCRETE.defaultBlockState());
                for (int y = 0; y <= 3; y++)
                    level.setBlockAndUpdate(stationOwner.above(y), Blocks.AIR.defaultBlockState());
            }
            equip(level.getServer().getPlayerList().getPlayer(client.player.getUUID()), cells.get(0));
        });
        advance(1);
    }

    private void positionForCell(Minecraft client) {
        if (serverPending || stageTicks < 80) return;
        Cell cell = cell();
        if (!client.player.getMainHandItem().is(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(cell.itemId))) {
            if (!serverPending) {
                runServer(client, "equip " + cell.kind + " " + cell.name, level ->
                        equip(level.getServer().getPlayerList().getPlayer(
                                client.player.getUUID()), cell));
            }
            return;
        }
        RingGeometry geometry = ClientRingState.geometry();
        if (!driveToChart(client, geometry, cell)) return;
        if (Math.abs(client.player.getX() - cell.cameraX) > 0.75) {
            teleportPlayer(client, cell.cameraX, cell.selected.getZ() + 1.5);
            return;
        }
        RingCreate610TrackTargetingDiagnostics.clear();
        previewBaseline = null;
        advance(2);
    }

    private void selectTrack(Minecraft client) {
        if (stageTicks < 30) return;
        Cell cell = cell();
        BlockPos image = presentation(cell.selected, cell.cameraX,
                ClientRingState.geometry());
        if (!(client.level.getBlockState(image).getBlock() instanceof TrackBlock)
                || !client.player.getMainHandItem().is(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.get(cell.itemId))) {
            if (stageTicks < 180) return;
            throw new IllegalStateException(cell.name + " client setup not visible: state="
                    + client.level.getBlockState(image) + " item="
                    + client.player.getMainHandItem() + " player=" + client.player.position());
        }
        InteractionResult result = click(client, image);
        if (!result.consumesAction())
            throw new IllegalStateException(cell.kind + " " + cell.name
                    + " first track click failed: " + result);
        advance(3);
    }

    private void verifyPreview(Minecraft client) {
        ItemStack stack = client.player.getMainHandItem();
        Cell cell = cell();
        BlockPos selected = stack.get(AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS);
        if (selected == null) {
            if (stageTicks == 80 && selectionFailureSnapshot == null && !serverPending) {
                runServer(client, "inspect missing " + cell.name + " selection", level -> {
                    ServerPlayer player = level.getServer().getPlayerList()
                            .getPlayer(client.player.getUUID());
                    ItemStack serverStack = player.getMainHandItem();
                    StringBuilder graphProbe = new StringBuilder("no-callback");
                    TrackTargetingBlockItem.withGraphLocation(
                            level, cell.selected, true, null, EdgePointType.STATION,
                            (overlap, location) -> graphProbe.replace(
                                    0, graphProbe.length(), overlap + "/" + location));
                    selectionFailureSnapshot = "clientPlayer=" + client.player.position()
                            + " serverPlayer=" + player.position()
                            + " clientState=" + client.level.getBlockState(
                                    presentation(cell.selected, client.player.getX(),
                                            ClientRingState.geometry()))
                            + " serverState=" + level.getBlockState(cell.selected)
                            + " clientComponent=null serverComponent="
                            + serverStack.get(AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS)
                            + " graphProbe=" + graphProbe;
                });
            }
            if (stageTicks < 120 || selectionFailureSnapshot == null) return;
            throw new IllegalStateException(cell.name + " selected component did not sync: "
                    + selectionFailureSnapshot);
        }
        if (!selected.equals(cell.selected))
            throw new IllegalStateException(cell.name + " selected component is not canonical: " + selected);
        if (stack.has(AllDataComponents.TRACK_TARGETING_ITEM_BEZIER))
            throw new IllegalStateException(cell.name + " straight selection unexpectedly has Bezier data");
        if (previewBaseline == null) {
            previewBaseline = stack.copy();
            return;
        }
        if (!ItemStack.isSameItemSameComponents(previewBaseline, stack))
            throw new IllegalStateException(cell.name + " client preview mutated authoritative stack components");
        RingCreate610TrackTargetingDiagnostics.Observation observed =
                RingCreate610TrackTargetingDiagnostics.latest();
        BlockPos expectedImage = presentation(cell.selected, client.player.getX(),
                ClientRingState.geometry());
        if (observed == null || !observed.canonical().equals(cell.selected)
                || !observed.presentation().equals(expectedImage)) {
            if (stageTicks < 100) return;
            throw new IllegalStateException(cell.name + " preview image mismatch observed=" + observed
                    + " expected=" + expectedImage);
        }
        if (stageTicks < 12) return;
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] {} preview PASS cell={} canonical={} presentation={} stackUnchanged=true",
                cell.kind, cell.name, cell.selected, expectedImage);
        advance(4);
    }

    private void placeTarget(Minecraft client) {
        if (stageTicks < 10) return;
        Cell cell = cell();
        BlockPos image = presentation(cell.station, cell.cameraX,
                ClientRingState.geometry());
        InteractionResult result = click(client, image.below());
        if (!result.consumesAction())
            throw new IllegalStateException(cell.kind + " " + cell.name
                    + " second placement click failed: " + result);
        verification = null;
        advance(5);
    }

    private void verifyTarget(Minecraft client) {
        if (serverPending || stageTicks < 50) return;
        if (verification == null) {
            Cell expected = cell();
            runServer(client, "verify " + expected.kind + " " + expected.name, level ->
                    verification = verifyServerTarget(level, expected));
            return;
        }
        if (!verification.passed)
            throw new IllegalStateException(verification.detail);
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] {} PASS cell={} {}",
                cell().kind, cell().name, verification.detail);
        cellIndex++;
        if (cellIndex == cells.size()) {
            chartHop = 0;
            advance(16);
            return;
        }
        chartHop = 0;
        advance(1);
    }

    private void cleanupStraightTargets(Minecraft client) {
        if (serverPending || stageTicks < 20) return;
        if (!straightCleanupRequested) {
            straightCleanupRequested = true;
            runServer(client, "remove straight targeting matrix", level -> {
                RingGeometry geometry = RingWorldServer.geometryFor(level);
                for (Cell cell : cells) {
                    level.setBlockAndUpdate(
                            canonical(geometry, cell.station), Blocks.AIR.defaultBlockState());
                    for (int dx = -12; dx <= 12; dx++) {
                        level.setBlockAndUpdate(
                                canonical(geometry, cell.selected.offset(dx, 0, 0)),
                                Blocks.AIR.defaultBlockState());
                    }
                }
            });
            return;
        }
        if (!Boolean.TRUE.equals(straightCleanupComplete)) {
            runServer(client, "verify straight targeting cleanup", level -> {
                RingGeometry geometry = RingWorldServer.geometryFor(level);
                boolean blocksRemoved = true;
                for (Cell cell : cells) {
                    blocksRemoved &= level.getBlockState(
                            canonical(geometry, cell.station)).isAir();
                    for (int dx = -12; dx <= 12; dx++) {
                        blocksRemoved &= level.getBlockState(
                                canonical(geometry, cell.selected.offset(dx, 0, 0))).isAir();
                    }
                }
                straightCleanupComplete = blocksRemoved
                        && com.simibubi.create.Create.RAILWAYS.trackNetworks.isEmpty();
                if (Boolean.TRUE.equals(straightCleanupComplete)) {
                    Set<ChunkPos> released = new HashSet<>();
                    for (Cell cell : cells) {
                        released.add(new ChunkPos(canonical(geometry, cell.station)));
                        for (int dx = -12; dx <= 12; dx++) {
                            released.add(new ChunkPos(canonical(
                                    geometry, cell.selected.offset(dx, 0, 0))));
                        }
                    }
                    for (ChunkPos chunk : released)
                        level.setChunkForced(chunk.x, chunk.z, false);
                }
            });
            return;
        }
        if (!CreateClient.RAILWAYS.trackNetworks.isEmpty()) return;
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] straight cleanup PASS graph=empty targets=removed");
        advance(6);
    }

    private static Verification verifyServerTarget(ServerLevel level, Cell cell) {
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        BlockPos stationOwner = canonical(geometry, cell.station);
        BlockEntity blockEntity = level.getBlockEntity(stationOwner);
        if (blockEntity == null)
            return new Verification(false, "missing " + cell.kind + " owner=" + stationOwner);
        ResourceLocation actualBlock = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(level.getBlockState(stationOwner).getBlock());
        if (!actualBlock.equals(cell.itemId))
            return new Verification(false, "wrong target block=" + actualBlock
                    + " expected=" + cell.itemId);
        TrackTargetingBehaviour<?> targeting = BlockEntityBehaviour.get(
                blockEntity, TrackTargetingBehaviour.TYPE);
        if (targeting == null || targeting.getEdgePoint() == null)
            return new Verification(false, cell.kind
                    + " targeting edge point is not live at " + stationOwner
                    + " tag=" + blockEntity.saveWithFullMetadata(level.registryAccess()));
        BlockPos selectedOwner = canonical(geometry, cell.selected);
        BlockPos expectedImage = RingCreate610TrackTargetingRelationship
                .canonicalOwnership(selectedOwner, null, geometry)
                .presentationImage(stationOwner.getX(), geometry).selectedOwner();
        BlockPos expectedDelta = expectedImage.subtract(stationOwner);
        CompoundTag tag = blockEntity.saveWithFullMetadata(level.registryAccess());
        BlockPos storedDelta = net.minecraft.nbt.NbtUtils.readBlockPos(
                tag, "TargetTrack").orElseThrow();
        if (!storedDelta.equals(expectedDelta))
            return new Verification(false, "noncompact TargetTrack=" + storedDelta
                    + " expected=" + expectedDelta + " tag=" + tag);
        BlockPos global = targeting.getGlobalPosition();
        if (!canonical(geometry, global).equals(selectedOwner))
            return new Verification(false, cell.kind
                    + " graph target does not canonicalize to owner: " + global);
        if (Math.abs(storedDelta.getX()) >= geometry.circumferenceBlocks() / 2)
            return new Verification(false, "station TargetTrack is not compact: " + storedDelta);
        if (targeting.getEdgePoint().getType() != cell.edgePointType)
            return new Verification(false, cell.kind + " created wrong edge-point type");
        return new Verification(true, "owner=" + stationOwner + " selected=" + selectedOwner
                + " targetImage=" + global + " delta=" + storedDelta
                + " edgePoint=" + targeting.getEdgePoint().getId());
    }

    private void prepareCurveCase(Minecraft client) {
        if (serverPending || stageTicks < 30) return;
        runServer(client, "prepare curved targeting case", level -> {
            if (curveCases == null) {
                curveCases = createCurveCases(RingWorldServer.geometryFor(level));
                String requested = System.getProperty(CURVED_START_PROPERTY, "");
                if (!requested.isEmpty()) {
                    int selected = -1;
                    for (int index = 0; index < curveCases.size(); index++) {
                        CurveCase candidate = curveCases.get(index);
                        if ((candidate.kind() + "-" + candidate.route()).equals(requested)) {
                            selected = index;
                            break;
                        }
                    }
                    if (selected < 0)
                        throw new IllegalStateException("unknown curved diagnostic start " + requested);
                    curveCaseIndex = selected;
                }
            }
            CurveCase current = curveCase();
            curveEndpoints = RingCreate610TrainGraphFixture.prepareCurveClientProbe(
                    level, current.route());
            BlockPos target = current.targetOwner();
            level.setBlockAndUpdate(target.below(), Blocks.WHITE_CONCRETE.defaultBlockState());
            for (int y = 0; y <= 3; y++)
                level.setBlockAndUpdate(target.above(y), Blocks.AIR.defaultBlockState());
        });
        advance(7);
    }

    private void selectCurveStart(Minecraft client) {
        if (serverPending || curveEndpoints == null || stageTicks < 40) return;
        RingGeometry geometry = ClientRingState.geometry();
        if (!driveToCurveStart(client, geometry)) return;
        BlockPos first = presentation(curveEndpoints.getFirst(), client.player.getX(), geometry);
        BlockPos second = presentation(curveEndpoints.get(1), first.getX(), geometry);
        if (!client.player.getMainHandItem().is(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        ResourceLocation.fromNamespaceAndPath("create", "track")))
                || !(client.level.getBlockState(first).getBlock() instanceof TrackBlock)
                || !(client.level.getBlockState(second).getBlock() instanceof TrackBlock)) return;
        if (!curveFirstClicked) {
            curveFirstClicked = true;
            InteractionResult result = click(client, first);
            if (!result.consumesAction())
                throw new IllegalStateException(curveCase().route()
                        + " curve first track click failed: " + result);
            return;
        }
        if (!Boolean.TRUE.equals(curveServerFirstCanonical)
                && !serverPending && stageTicks % 5 == 0) {
            runServer(client, "validate curved first component", level -> {
                ServerPlayer player = level.getServer().getPlayerList()
                        .getPlayer(client.player.getUUID());
                TrackPlacement.ConnectingFrom serverSelected = player == null ? null
                        : player.getMainHandItem().get(AllDataComponents.TRACK_CONNECTING_FROM);
                curveServerFirstCanonical = serverSelected != null
                        && serverSelected.pos().equals(curveEndpoints.getFirst());
            });
            return;
        }
        if (!Boolean.TRUE.equals(curveServerFirstCanonical)) {
            if (stageTicks >= 100 && stageTicks % 40 == 0
                    && client.player.getMainHandItem().get(
                            AllDataComponents.TRACK_CONNECTING_FROM) == null)
                curveFirstClicked = false;
            return;
        }
        TrackPlacement.ConnectingFrom selected = client.player.getMainHandItem().get(
                AllDataComponents.TRACK_CONNECTING_FROM);
        if (selected == null) return;
        if (!selected.pos().equals(curveEndpoints.getFirst()))
            throw new IllegalStateException("curve start is noncanonical: " + selected);
        advance(8);
    }

    private void connectCurveEnd(Minecraft client) {
        if (serverPending || stageTicks < 10) return;
        RingGeometry geometry = ClientRingState.geometry();
        if (!driveToCurveEnd(client, geometry)) return;
        BlockPos second = presentation(curveEndpoints.get(1), client.player.getX(), geometry);
        if (!curveSecondClicked) {
            curveSecondClicked = true;
            InteractionResult result = click(client, second);
            if (!result.consumesAction())
                throw new IllegalStateException(curveCase().route()
                        + " curve second track click failed: " + result);
            advance(9);
        }
    }

    private void selectCurveSegment(Minecraft client) {
        if ((!Boolean.TRUE.equals(curveServerConnected)
                || !Boolean.TRUE.equals(curveServerSelectionCleared))
                && !serverPending && stageTicks >= 20 && stageTicks % 5 == 0) {
            runServer(client, "validate curved connection", level -> {
                CurveOwnerProbe probe = findServerCurveOwner(level);
                curveServerConnected = probe.connected();
                curveServerConnectionSummary = probe.summary();
                ServerPlayer player = level.getServer().getPlayerList()
                        .getPlayer(client.player.getUUID());
                curveServerSelectionCleared = player != null && !player.getMainHandItem()
                        .has(AllDataComponents.TRACK_CONNECTING_FROM);
            });
            return;
        }
        TrackBlockOutline.BezierPointSelection selection = curveSelection(client);
        if (!Boolean.TRUE.equals(curveServerConnected)
                || !Boolean.TRUE.equals(curveServerSelectionCleared)
                || selection == null) return;
        RingGeometry geometry = ClientRingState.geometry();
        curveCanonicalOwner = canonical(geometry, selectionOwner(selection));
        curveCanonicalTarget = canonical(geometry, selection.loc().curveTarget());
        ResourceLocation itemId = curveItemId();
        if (!client.player.getMainHandItem().is(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(itemId))) {
            if (!serverPending) runServer(client, "equip curved " + curveKind(), level ->
                    equip(level.getServer().getPlayerList().getPlayer(
                            client.player.getUUID()), curveCell()));
            return;
        }
        selection = curveSelection(client);
        if (selection == null) return;
        if (!curveSelectionSent) {
            curveSelectionSent = true;
            TrackTargetingBlockItem item = (TrackTargetingBlockItem)
                    client.player.getMainHandItem().getItem();
            if (!item.useOnCurve(selection, client.player.getMainHandItem()))
                throw new IllegalStateException(curveKind()
                        + " native curve selection was not consumed");
        }
        advance(10);
    }

    private void verifyCurveSelection(Minecraft client) {
        ItemStack stack = client.player.getMainHandItem();
        BlockPos selected = stack.get(AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS);
        BezierTrackPointLocation bezier = stack.get(AllDataComponents.TRACK_TARGETING_ITEM_BEZIER);
        if (selected == null || bezier == null) {
            if (stageTicks < 120) return;
            throw new IllegalStateException(curveKind() + " curved component did not sync");
        }
        if (!selected.equals(curveCanonicalOwner)
                || !bezier.curveTarget().equals(curveCanonicalTarget))
            throw new IllegalStateException(curveKind()
                    + " curved component is noncanonical: " + selected + "/" + bezier);
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] {} curved selection PASS route={} owner={} target={} segment={} canonicalStack=true compactRelationship=true",
                curveKind(), curveCase().route(), selected, bezier.curveTarget(),
                bezier.segment());
        advance(11);
    }

    private void placeCurveTarget(Minecraft client) {
        if (stageTicks < 10) return;
        RingGeometry geometry = ClientRingState.geometry();
        BlockPos target = presentation(curveCell().station, client.player.getX(), geometry);
        if (Math.abs(client.player.getX() - (target.getX() + .5)) > 4.5
                || Math.abs(client.player.getZ() - (target.getZ() + .5)) > 4.5) {
            if (!curveTargetApproachRequested) {
                curveTargetApproachRequested = true;
                teleportPlayer(client, geometry.wrapBlockX(target.getX()) + .5,
                        target.getZ() + .5);
            }
            return;
        }
        InteractionResult result = click(client, target.below());
        if (!result.consumesAction())
            throw new IllegalStateException(curveKind() + " curved placement failed: " + result);
        verification = null;
        advance(12);
    }

    private void verifyCurveTarget(Minecraft client) {
        if (serverPending || stageTicks < 50) return;
        if (verification != null && !verification.passed && stageTicks < 200) {
            if (targetFailureDiagnostics != null && stageTicks == 120)
                RingWorldMod.LOGGER.info(
                        "[create-train-targeting-c3] client targeting lifecycle {}",
                        diagnoseClientTargeting(client));
            if (stageTicks % 10 == 0) verification = null;
            return;
        }
        if (verification == null) {
            Cell expected = curveCell();
            runServer(client, "verify curved " + expected.kind, level -> {
                Verification base = verifyServerTarget(level, expected);
                if (!base.passed) {
                    if (targetFailureDiagnostics == null) {
                        targetFailureDiagnostics = diagnoseServerTargeting(level, expected);
                        RingWorldMod.LOGGER.info(
                                "[create-train-targeting-c3] server targeting lifecycle {}",
                                targetFailureDiagnostics);
                    }
                    verification = base;
                    return;
                }
                CompoundTag tag = level.getBlockEntity(expected.station)
                        .saveWithFullMetadata(level.registryAccess());
                if (!tag.contains("Bezier")) {
                    verification = new Verification(false, expected.kind
                            + " omitted curved Bezier NBT: " + tag);
                    return;
                }
                RingGeometry geometry = RingWorldServer.geometryFor(level);
                BlockPos key = net.minecraft.nbt.NbtUtils.readBlockPos(
                        tag.getCompound("Bezier"), "Key").orElseThrow();
                BlockPos reconstructed = expected.station.offset(key);
                if (!canonical(geometry, reconstructed).equals(curveCanonicalTarget)
                        || Math.abs(key.getX()) >= geometry.circumferenceBlocks() / 2) {
                    verification = new Verification(false, expected.kind
                            + " persisted noncompact Bezier relation key=" + key
                            + " expectedTarget=" + curveCanonicalTarget + " tag=" + tag);
                    return;
                }
                BlockEntity blockEntity = level.getBlockEntity(
                        canonical(geometry, expected.station));
                TrackTargetingBehaviour<?> targeting = BlockEntityBehaviour.get(
                        blockEntity, TrackTargetingBehaviour.TYPE);
                verifiedServerPointId = targeting.getEdgePoint().getId();
                verifiedPointInventory = RingCreate610TrainGraphFixture
                        .curvePointInventory(level);
                verification = new Verification(true, base.detail + " bezier="
                        + tag.get("Bezier") + " inventory=" + verifiedPointInventory);
            });
            return;
        }
        if (!verification.passed) throw new IllegalStateException(verification.detail);
        if (!verifyClientCurvePoint(client)) return;
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] {} curved PASS route={} {} graphPointSync=true",
                curveKind(), curveCase().route(), verification.detail);
        if (curveCase().durable()) {
            if (durableCurveSnapshot == null && !serverPending) {
                runServer(client, "capture durable curved targeting", level ->
                {
                    durableCurveSnapshot = RingCreate610TrainGraphFixture
                            .curveClientProbeSnapshot(level, curveEndpoints);
                    durablePointInventory = RingCreate610TrainGraphFixture
                            .curvePointInventory(level);
                });
                return;
            }
            advance(13);
            return;
        }
        if (curveCase().overlapProbe() != OverlapProbe.NONE) {
            advance(17);
            return;
        }
        advance(15);
    }

    private void disconnectDurableCurve(Minecraft client) {
        if (serverPending || durableCurveSnapshot == null || stageTicks < 30) return;
        ClientWorldLifecycle.disconnect(client,
                Component.literal("RingWorld Create curved targeting durable reopen"));
        advance(14);
    }

    private void verifyDurableCurve(Minecraft client) {
        if (!reopenRequested || serverPending || stageTicks < 80) return;
        if (durableReopenVerification == null) {
            runServer(client, "verify durable curved targeting", level -> {
                Verification target = verifyServerTarget(level, curveCell());
                RingCreate610TrainGraphFixture.CurveProbeSnapshot graph =
                        RingCreate610TrainGraphFixture.curveClientProbeSnapshot(
                                level, curveEndpoints);
                durableReopenVerification = target.passed
                        && graph.equals(durableCurveSnapshot)
                        && RingCreate610TrainGraphFixture.curvePointInventory(level)
                                .equals(durablePointInventory)
                        ? new Verification(true, target.detail + " graph=" + graph
                                + " points=" + durablePointInventory)
                        : new Verification(false, "durable curved targeting mismatch target="
                                + target + " expectedGraph=" + durableCurveSnapshot
                                + " observedGraph=" + graph + " expectedPoints="
                                + durablePointInventory + " observedPoints="
                                + RingCreate610TrainGraphFixture.curvePointInventory(level));
            });
            return;
        }
        if (!durableReopenVerification.passed)
            throw new IllegalStateException(durableReopenVerification.detail);
        if (!CreateClient.RAILWAYS.trackNetworks.containsKey(
                durableCurveSnapshot.graphId())) return;
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] {} curved durable reopen PASS route={} {} clientGraphSync=true",
                curveKind(), curveCase().route(), durableReopenVerification.detail);
        advance(15);
    }

    private boolean verifyClientCurvePoint(Minecraft client) {
        RingGeometry geometry = ClientRingState.geometry();
        BlockPos target = presentation(curveCase().targetOwner(), client.player.getX(), geometry);
        BlockEntity blockEntity = client.level.getBlockEntity(target);
        TrackTargetingBehaviour<?> targeting = blockEntity == null ? null
                : BlockEntityBehaviour.get(blockEntity, TrackTargetingBehaviour.TYPE);
        if (targeting == null || targeting.getEdgePoint() == null
                || verifiedServerPointId == null) return false;
        if (targeting.getEdgePoint().getType() != curveCase().edgePointType()
                || !verifiedServerPointId.equals(targeting.getEdgePoint().getId()))
            throw new IllegalStateException("client curved point differs from server type/id: "
                    + targeting.getEdgePoint().getType() + "/"
                    + targeting.getEdgePoint().getId() + " expected="
                    + curveCase().edgePointType().getId() + "/" + verifiedServerPointId);
        return true;
    }

    private void probeCurveOverlap(Minecraft client) {
        OverlapProbe probe = curveCase().overlapProbe();
        if (probe == OverlapProbe.NONE)
            throw new IllegalStateException("overlap stage has no probe");
        if (serverPending || stageTicks < 20) return;
        if (overlapBefore == null) {
            runServer(client, "capture " + probe + " baseline", level -> {
                RingCreate610TrainGraphFixture.CurvePointInventory inventory =
                        RingCreate610TrainGraphFixture.curvePointInventory(level);
                requireSingleExpectedPoint(inventory, curveCase().edgePointType());
                overlapBefore = inventory;
            });
            return;
        }
        ResourceLocation observerId = ResourceLocation.fromNamespaceAndPath(
                "create", "track_observer");
        if (!client.player.getMainHandItem().is(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(observerId))) {
            runServer(client, "equip observer overlap probe", level -> equip(
                    level.getServer().getPlayerList().getPlayer(client.player.getUUID()),
                    new Cell("observer", "overlap", observerId, EdgePointType.OBSERVER,
                            curveCanonicalOwner, curveCase().targetOwner(),
                            curveCase().cameraX())));
            return;
        }
        TrackBlockOutline.BezierPointSelection selection = curveSelection(client);
        if (selection == null) return;
        if (!overlapSelectionSent) {
            overlapSelectionSent = true;
            TrackTargetingBlockItem item = (TrackTargetingBlockItem)
                    client.player.getMainHandItem().getItem();
            if (!item.useOnCurve(selection, client.player.getMainHandItem()))
                throw new IllegalStateException(probe + " native observer selection not consumed");
            return;
        }
        if (overlapValidated == null) {
            if (stageTicks < 80) return;
            runServer(client, "verify " + probe + " native overlap", level -> {
                ServerPlayer player = level.getServer().getPlayerList()
                        .getPlayer(client.player.getUUID());
                ItemStack stack = player.getMainHandItem();
                BlockPos selected = stack.get(
                        AllDataComponents.TRACK_TARGETING_ITEM_SELECTED_POS);
                BezierTrackPointLocation bezier = stack.get(
                        AllDataComponents.TRACK_TARGETING_ITEM_BEZIER);
                boolean allowed = selected != null && bezier != null;
                if ((selected == null) != (bezier == null))
                    throw new IllegalStateException(probe
                            + " produced a partial synchronized selection: " + stack);
                if (allowed && (!selected.equals(curveCanonicalOwner)
                        || !bezier.curveTarget().equals(curveCanonicalTarget)))
                    throw new IllegalStateException(probe
                            + " synchronized noncanonical/noncompact components: " + stack);
                overlapAfter = RingCreate610TrainGraphFixture.curvePointInventory(level);
                if (!overlapBefore.equals(overlapAfter))
                    throw new IllegalStateException(probe + " mutated edge points before="
                            + overlapBefore + " after=" + overlapAfter);
                requireSingleExpectedPoint(overlapAfter, curveCase().edgePointType());
                overlapDecision = allowed ? "allow" : "reject";
                overlapValidated = true;
            });
            return;
        }
        if (!Boolean.TRUE.equals(overlapValidated)) return;
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] curved observer overlap PROBE kind={} nativeDecision={} packetClassifiesObserverAsStation=true inventoryBefore={} inventoryAfter={} pointMutation=false overlapBehaviorUnqualified=true",
                probe.id(), overlapDecision, overlapBefore, overlapAfter);
        advance(15);
    }

    private static void requireSingleExpectedPoint(
            RingCreate610TrainGraphFixture.CurvePointInventory inventory,
            EdgePointType<?> expected) {
        int stations = expected == EdgePointType.STATION ? 1 : 0;
        int signals = expected == EdgePointType.SIGNAL ? 1 : 0;
        int observers = expected == EdgePointType.OBSERVER ? 1 : 0;
        if (inventory.stations() != stations || inventory.signals() != signals
                || inventory.observers() != observers)
            throw new IllegalStateException("wrong edge-point inventory for "
                    + expected.getId() + ": " + inventory);
    }

    private void cleanupCurveCase(Minecraft client) {
        if (serverPending || stageTicks < 20) return;
        if (!cleanupRequested) {
            cleanupRequested = true;
            runServer(client, "remove curved targeting case", level -> {
                level.setBlockAndUpdate(curveCase().targetOwner(), Blocks.AIR.defaultBlockState());
                RingCreate610TrainGraphFixture.removeCurveClientProbe(level, curveEndpoints);
            });
            return;
        }
        if (!Boolean.TRUE.equals(cleanupComplete)) {
            runServer(client, "verify curved targeting cleanup", level ->
                    cleanupComplete = com.simibubi.create.Create.RAILWAYS.trackNetworks.isEmpty()
                            && level.getBlockState(curveCase().targetOwner()).isAir());
            return;
        }
        if (!CreateClient.RAILWAYS.trackNetworks.isEmpty()) return;
        RingWorldMod.LOGGER.info(
                "[create-train-targeting-c3] curved cleanup PASS kind={} route={} graph=empty target=removed",
                curveKind(), curveCase().route());
        curveCaseIndex++;
        if (curveCaseIndex == curveCases.size()) {
            finishSuccessful(client);
            return;
        }
        resetCurveCaseState();
        advance(6);
    }

    private void resetCurveCaseState() {
        chartHop = 0;
        curveEndpoints = null;
        curveServerFirstCanonical = null;
        curveServerConnected = null;
        curveServerSelectionCleared = null;
        curveServerConnectionSummary = null;
        curveCanonicalOwner = null;
        curveCanonicalTarget = null;
        curveFirstClicked = false;
        curveSecondApproachRequested = false;
        curveTargetApproachRequested = false;
        curveSecondClicked = false;
        curveSelectionSent = false;
        durableCurveSnapshot = null;
        durablePointInventory = null;
        durableReopenVerification = null;
        verifiedServerPointId = null;
        verifiedPointInventory = null;
        reopenRequested = false;
        overlapBefore = null;
        overlapAfter = null;
        overlapDecision = null;
        overlapValidated = null;
        overlapSelectionSent = false;
        verification = null;
        targetFailureDiagnostics = null;
        cleanupRequested = false;
        cleanupComplete = null;
    }

    private TrackBlockOutline.BezierPointSelection curveSelection(Minecraft client) {
        RingGeometry geometry = ClientRingState.geometry();
        BlockPos first = presentation(curveEndpoints.getFirst(), client.player.getX(), geometry);
        for (int dx = -20; dx <= 20; dx++) {
            for (int z = 72; z <= 100; z++) {
                BlockEntity raw = client.level.getBlockEntity(
                        new BlockPos(first.getX() + dx, Y, z));
                if (raw == null || raw.getClass() != TrackBlockEntity.class) continue;
                TrackBlockEntity track = (TrackBlockEntity) raw;
                TrackBlockOutline.BezierPointSelection selection = curveSelection(track, raw);
                if (selection != null) return selection;
            }
        }
        return null;
    }

    private static TrackBlockOutline.BezierPointSelection curveSelection(
            TrackBlockEntity track, BlockEntity raw) {
        try {
            Object rawConnections = raw.getClass().getMethod("getConnections").invoke(raw);
            if (!(rawConnections instanceof java.util.Map<?, ?> connections)) return null;
            Object connection = connections.values().stream().filter(candidate -> {
                try {
                    return (boolean) candidate.getClass().getMethod("isPrimary").invoke(candidate);
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("exact primary-curve ABI drift", failure);
                }
            }).findFirst().orElse(null);
            if (connection == null) return null;
            int count = (int) connection.getClass().getMethod("getSegmentCount")
                    .invoke(connection);
            int segment = Math.max(1, count / 2);
            double t = (float) connection.getClass().getMethod("getSegmentT", int.class)
                    .invoke(connection, segment);
            BlockPos key = (BlockPos) connection.getClass().getMethod("getKey")
                    .invoke(connection);
            Vec3 position = (Vec3) connection.getClass().getMethod("getPosition", double.class)
                    .invoke(connection, t);
            Object axes = connection.getClass().getField("axes").get(connection);
            Vec3 direction = (Vec3) axes.getClass().getMethod("getFirst").invoke(axes);
            return new TrackBlockOutline.BezierPointSelection(track,
                    new BezierTrackPointLocation(key, segment),
                    position, Vec3.ZERO, direction);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact curved targeting fixture ABI drift", failure);
        }
    }

    private static BlockPos selectionOwner(
            TrackBlockOutline.BezierPointSelection selection) {
        try {
            Object owner = selection.getClass().getMethod("blockEntity").invoke(selection);
            if (!(owner instanceof BlockEntity blockEntity))
                throw new IllegalStateException("curve selection owner is not a block entity");
            return blockEntity.getBlockPos();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact curved targeting fixture ABI drift", failure);
        }
    }

    private CurveOwnerProbe findServerCurveOwner(ServerLevel level) {
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        BlockPos first = curveEndpoints.getFirst();
        List<String> owners = new ArrayList<>();
        for (int dx = -20; dx <= 20; dx++) {
            int x = geometry.wrapBlockX(first.getX() + dx);
            for (int z = 72; z <= 100; z++) {
                BlockPos owner = new BlockPos(x, Y, z);
                BlockEntity raw = level.getBlockEntity(owner);
                if (raw == null || raw.getClass() != TrackBlockEntity.class) continue;
                String summary = connectionSummary(raw);
                if (summary.equals("no-block-entity") || summary.equals("[]")) continue;
                owners.add(owner.toShortString() + "=" + summary);
            }
        }
        try {
            Object snapshot = RingCreate610TrainGraphFixture.curveClientProbeSnapshot(
                    level, curveEndpoints);
            return new CurveOwnerProbe(true, owners + " snapshot=" + snapshot);
        } catch (IllegalStateException notReady) {
            return new CurveOwnerProbe(false, owners + " pending=" + notReady.getMessage());
        }
    }

    private static boolean hasConnection(BlockEntity raw, BlockPos expectedKey) {
        try {
            Object rawConnections = raw.getClass().getMethod("getConnections").invoke(raw);
            if (!(rawConnections instanceof java.util.Map<?, ?> connections)) return false;
            for (Object connection : connections.values()) {
                boolean primary = (boolean) connection.getClass().getMethod("isPrimary")
                        .invoke(connection);
                BlockPos key = (BlockPos) connection.getClass().getMethod("getKey")
                        .invoke(connection);
                if (expectedKey.equals(key)) return true;
            }
            return false;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("exact curved targeting fixture ABI drift", failure);
        }
    }

    private static String connectionSummary(BlockEntity raw) {
        if (raw == null) return "no-block-entity";
        try {
            Object rawConnections = raw.getClass().getMethod("getConnections").invoke(raw);
            if (!(rawConnections instanceof java.util.Map<?, ?> connections))
                return "not-a-map:" + rawConnections;
            List<String> values = new ArrayList<>();
            for (Object connection : connections.values()) {
                boolean primary = (boolean) connection.getClass().getMethod("isPrimary")
                        .invoke(connection);
                BlockPos key = (BlockPos) connection.getClass().getMethod("getKey")
                        .invoke(connection);
                values.add(key + "/primary=" + primary);
            }
            return values.toString();
        } catch (ReflectiveOperationException failure) {
            return "abi-error:" + failure;
        }
    }

    private static String diagnoseServerTargeting(ServerLevel level, Cell cell) {
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        BlockPos station = canonical(geometry, cell.station);
        BlockEntity stationBe = level.getBlockEntity(station);
        TrackTargetingBehaviour<?> behaviour = stationBe == null ? null
                : BlockEntityBehaviour.get(stationBe, TrackTargetingBehaviour.TYPE);
        if (behaviour == null) return "side=server station=" + station + " behaviour=null";
        BlockPos trackOwner = behaviour.getGlobalPosition();
        BezierTrackPointLocation raw = behaviour.getTargetBezier();
        BlockEntity trackBe = level.getBlockEntity(trackOwner);
        String keys = trackBe instanceof RingCreate610TrackBlockEntityAccess access
                ? access.ringworld$connectionKeys().toString() : "not-track-be";
        TrackGraphLocation rawLocation = behaviour.determineGraphLocation();
        BlockPos canonicalTarget = raw == null ? null
                : canonical(geometry, raw.curveTarget());
        BezierTrackPointLocation corrected = raw == null ? null
                : new BezierTrackPointLocation(canonicalTarget, raw.segment());
        TrackGraphLocation correctedLocation = corrected == null ? null
                : TrackGraphHelper.getBezierGraphLocationAt(level, trackOwner,
                        behaviour.getTargetDirection(), corrected);
        String edge = "null";
        if (correctedLocation != null) {
            List<String> directedEdges = new ArrayList<>();
            for (var location : correctedLocation.graph.getNodes()) {
                var from = correctedLocation.graph.locateNode(location);
                for (var entry : correctedLocation.graph.getConnectionsFrom(from).entrySet()) {
                    Object directed = entry.getValue();
                    directedEdges.add(location + "->" + entry.getKey().getLocation()
                            + "/winding="
                            + ((RingCreate610TrackEdgeAccess) directed).ringworld$xWindingLaps());
                }
            }
            edge = "graphIdentity=" + System.identityHashCode(correctedLocation.graph)
                    + "/position=" + correctedLocation.position
                    + "/directedEdges=" + directedEdges;
        }
        CompoundTag tag = stationBe.saveWithFullMetadata(level.registryAccess());
        UUID id = tag.getUUID("Id");
        int graphPointOwners = 0;
        for (var graph : com.simibubi.create.Create.RAILWAYS.trackNetworks.values())
            if (graph.getPoint(cell.edgePointType, id) != null) graphPointOwners++;
        return "side=server levelIdentity=" + System.identityHashCode(level)
                + " station=" + station + "/beIdentity=" + System.identityHashCode(stationBe)
                + " TargetTrack=" + tag.get("TargetTrack") + "/Bezier=" + tag.get("Bezier")
                + " reconstructedOwner=" + trackOwner + "/rawBezier=" + raw
                + "/canonicalBezier=" + corrected + "/trackBeIdentity="
                + System.identityHashCode(trackBe) + "/connectionKeys=" + keys
                + "/rawGraphLocation=" + rawLocation + "/canonicalGraphLocation=" + edge
                + "/edgePointField=" + behaviour.getEdgePoint()
                + "/graphPointOwners=" + graphPointOwners;
    }

    private static String diagnoseClientTargeting(Minecraft client) {
        RingGeometry geometry = ClientRingState.geometry();
        CurveCase current = INSTANCE.curveCase();
        BlockPos station = presentation(current.targetOwner(), client.player.getX(), geometry);
        BlockEntity stationBe = client.level.getBlockEntity(station);
        TrackTargetingBehaviour<?> behaviour = stationBe == null ? null
                : BlockEntityBehaviour.get(stationBe, TrackTargetingBehaviour.TYPE);
        if (behaviour == null) return "side=client station=" + station + " behaviour=null";
        BlockPos trackOwner = behaviour.getGlobalPosition();
        BezierTrackPointLocation raw = behaviour.getTargetBezier();
        BlockEntity trackBe = client.level.getBlockEntity(trackOwner);
        String keys = trackBe instanceof RingCreate610TrackBlockEntityAccess access
                ? access.ringworld$connectionKeys().toString() : "not-track-be";
        return "side=client levelIdentity=" + System.identityHashCode(client.level)
                + "/chartX=" + client.player.getX() + "/station=" + station
                + "/beIdentity=" + System.identityHashCode(stationBe)
                + "/reconstructedOwner=" + trackOwner + "/rawBezier=" + raw
                + "/trackBeIdentity=" + System.identityHashCode(trackBe)
                + "/connectionKeys=" + keys + "/graphLocation="
                + behaviour.determineGraphLocation() + "/edgePointField="
                + behaviour.getEdgePoint();
    }

    private String curveKind() {
        return curveCase().kind();
    }

    private ResourceLocation curveItemId() {
        return curveCase().itemId();
    }

    private Cell curveCell() {
        CurveCase current = curveCase();
        return new Cell(current.kind(), current.route() + "-curved",
                current.itemId(), current.edgePointType(), curveCanonicalOwner,
                current.targetOwner(), current.cameraX());
    }

    private static void finishSuccessful(Minecraft client) {
        if (ConnectivityHandler.class.getName().isEmpty()
                || Navigation.class.getName().isEmpty()) {
            throw new IllegalStateException("strict common target resolution failed");
        }
        RingCreate610BootFixture.ensureAllStrictCommonTargetsTransformed();
        int commonMixins = RingCreate610MixinPlugin.appliedServerMixinCount();
        int clientListMixins = RingCreate610MixinPlugin.appliedClientMixinCount();
        if (commonMixins != RingCreate610MixinPlugin.expectedServerMixinCount() || clientListMixins != RingCreate610MixinPlugin.expectedClientMixinCount()) {
            throw new IllegalStateException("unexpected exact-tuple activation common="
                    + commonMixins + " clientList=" + clientListMixins);
        }
        String prefix = Boolean.getBoolean(CURVED_ONLY_PROPERTY)
                ? "curvedOnlyDiagnostic=true "
                : "normalHighLowStations=PASS normalHighLowSignals=PASS "
                        + "normalHighLowObservers=PASS straight=true ";
        finish(client, true, prefix
                + "normalHighLowCurvedStations=PASS normalHighLowCurvedSignals=PASS "
                + "curvedObserverBasic=PASS curvedObserverType=OBSERVER "
                + "curvedObserverNativeSelectionClassification=STATION "
                + "curvedObserverOverlapProbes=RECORDED overlapBehaviorUnqualified=true "
                + "durableReopen=true cleanup=true "
                + "realTwoClick=true canonicalStack=true transientPreview=true "
                + "compactTarget=true edgePoint=true commonMixins=" + commonMixins
                + " clientListMixins=" + clientListMixins
                + " totalPhysicalClientMixins=" + (commonMixins + clientListMixins));
    }

    private static void addCells(List<Cell> target, String kind, String itemPath,
            EdgePointType<?> edgePointType, int circumference,
            int normalZ, int highZ, int lowZ) {
        ResourceLocation itemId = ResourceLocation.fromNamespaceAndPath("create", itemPath);
        target.add(new Cell(kind, "normal", itemId, edgePointType,
                new BlockPos(600, Y, normalZ), new BlockPos(608, Y, normalZ + 3), 604.0));
        target.add(new Cell(kind, "high", itemId, edgePointType,
                new BlockPos(circumference - 2, Y, highZ),
                new BlockPos(6, Y, highZ + 3), circumference + 2.0));
        target.add(new Cell(kind, "low", itemId, edgePointType,
                new BlockPos(2, Y, lowZ), new BlockPos(circumference - 6, Y, lowZ + 3), -2.0));
    }

    private static List<CurveCase> createCurveCases(RingGeometry geometry) {
        int circumference = geometry.circumferenceBlocks();
        ResourceLocation station = ResourceLocation.fromNamespaceAndPath(
                "create", "track_station");
        ResourceLocation signal = ResourceLocation.fromNamespaceAndPath(
                "create", "track_signal");
        ResourceLocation observer = ResourceLocation.fromNamespaceAndPath(
                "create", "track_observer");
        return List.of(
                new CurveCase("station", "normal", station, EdgePointType.STATION,
                        new BlockPos(512, Y, 94), 512.5, false, OverlapProbe.NONE),
                new CurveCase("station", "high", station, EdgePointType.STATION,
                        new BlockPos(4, Y, 94), circumference + 2.5, false, OverlapProbe.NONE),
                new CurveCase("station", "low", station, EdgePointType.STATION,
                        new BlockPos(circumference - 4, Y, 94), -2.5, false, OverlapProbe.NONE),
                new CurveCase("signal", "normal", signal, EdgePointType.SIGNAL,
                        new BlockPos(514, Y, 96), 512.5, false, OverlapProbe.NONE),
                new CurveCase("signal", "high", signal, EdgePointType.SIGNAL,
                        new BlockPos(6, Y, 96), circumference + 2.5, false, OverlapProbe.NONE),
                new CurveCase("signal", "low", signal, EdgePointType.SIGNAL,
                        new BlockPos(circumference - 6, Y, 96), -2.5, true, OverlapProbe.NONE),
                new CurveCase("observer", "normal", observer, EdgePointType.OBSERVER,
                        new BlockPos(516, Y, 98), 512.5, true, OverlapProbe.NONE),
                new CurveCase("station", "normal", station, EdgePointType.STATION,
                        new BlockPos(518, Y, 98), 512.5, false,
                        OverlapProbe.STATION_VS_OBSERVER),
                new CurveCase("observer", "normal", observer, EdgePointType.OBSERVER,
                        new BlockPos(520, Y, 98), 512.5, false,
                        OverlapProbe.OBSERVER_VS_OBSERVER));
    }

    private CurveCase curveCase() {
        if (curveCases == null || curveCaseIndex < 0 || curveCaseIndex >= curveCases.size())
            throw new IllegalStateException("curved targeting case is not initialized");
        return curveCases.get(curveCaseIndex);
    }

    private boolean driveToCurveStart(Minecraft client, RingGeometry geometry) {
        String route = curveCase().route();
        if (route.equals("normal")) {
            if (Math.abs(client.player.getX() - 502.5) < 5.0) return true;
            if (chartHop == 0) {
                chartHop = 1;
                teleportPlayer(client, 502.5, 78.5);
            }
            return false;
        }
        if (route.equals("low")) {
            double x = client.player.getX();
            if (Math.abs(x + 7.5) < 1.5) {
                client.options.keyUp.setDown(false);
                return true;
            }
            if (chartHop == 0 && x > 1_900.0) {
                chartHop = 1;
                teleportPlayer(client, 1_600.5, 78.5);
            } else if (chartHop == 0) {
                chartHop = 3;
                teleportPlayer(client, 7.5, 78.5);
            } else if (chartHop == 1 && Math.abs(x - 1_600.5) < 8.0) {
                chartHop = 2;
                teleportPlayer(client, 800.5, 78.5);
            } else if (chartHop == 2 && Math.abs(x - 800.5) < 8.0) {
                chartHop = 3;
                teleportPlayer(client, 7.5, 78.5);
            } else if (chartHop == 3 && Math.abs(x - 7.5) < 8.0) {
                chartHop = 4;
                orientWest(client);
                client.options.keyUp.setDown(true);
            } else if (chartHop == 4) {
                orientWest(client);
                client.options.keyUp.setDown(true);
            }
            return false;
        }
        double target = geometry.circumferenceBlocks() - 7.5;
        double x = client.player.getX();
        if (Math.abs(x - target) < 5.0) return true;
        if (chartHop == 0 && x < 700.0) {
            chartHop = 1;
            teleportPlayer(client, 800.5, 78.5);
        } else if (chartHop == 1 && Math.abs(x - 800.5) < 8.0) {
            chartHop = 2;
            teleportPlayer(client, 1_600.5, 78.5);
        } else if (chartHop == 2 && Math.abs(x - 1_600.5) < 8.0) {
            chartHop = 3;
            teleportPlayer(client, target, 78.5);
        }
        return false;
    }

    private boolean driveToCurveEnd(Minecraft client, RingGeometry geometry) {
        double expectedX = switch (curveCase().route()) {
            case "normal" -> 512.5;
            case "high" -> geometry.circumferenceBlocks() + 2.5;
            case "low" -> 1.5;
            default -> throw new IllegalStateException("unknown curve route " + curveCase().route());
        };
        if (Math.abs(client.player.getX() - expectedX) <= 5.0
                && Math.abs(client.player.getZ() - 90.5) <= 5.0) return true;
        if (!curveSecondApproachRequested) {
            curveSecondApproachRequested = true;
            teleportPlayer(client, geometry.wrapBlockX((int) Math.floor(expectedX)) + .5,
                    90.5);
        }
        return false;
    }

    private static void equip(ServerPlayer player, Cell cell) {
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, new ItemStack(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(cell.itemId)));
        player.containerMenu.broadcastChanges();
    }

    private boolean driveToChart(Minecraft client, RingGeometry geometry, Cell cell) {
        double x = client.player.getX();
        if (cell.name.equals("normal")) {
            if (Math.abs(x - cell.cameraX) < 5.0) return true;
            if (chartHop++ == 0) teleportPlayer(client, cell.cameraX, cell.selected.getZ() + 1.5);
            return false;
        }
        if (cell.name.equals("high")) {
            double target = cell.cameraX;
            if (Math.abs(x - target) < 5.0) return true;
            if (chartHop == 0 && x < 700.0) {
                chartHop = 1;
                teleportPlayer(client, 800.0, cell.selected.getZ() + 1.5);
            } else if (chartHop == 1 && Math.abs(x - 800.0) < 8.0) {
                chartHop = 2;
                teleportPlayer(client, 1600.0, cell.selected.getZ() + 1.5);
            } else if (chartHop == 2 && Math.abs(x - 1600.0) < 8.0) {
                chartHop = 3;
                teleportPlayer(client, target, cell.selected.getZ() + 1.5);
            }
            return false;
        }
        double target = -2.0;
        if (Math.abs(x - target) < 1.5) {
            client.options.keyUp.setDown(false);
            return true;
        }
        if (chartHop == 0 && x > 1900.0) {
            chartHop = 1;
            teleportPlayer(client, 1600.0, cell.selected.getZ() + 1.5);
        } else if (chartHop == 1 && Math.abs(x - 1600.0) < 8.0) {
            chartHop = 2;
            teleportPlayer(client, 800.0, cell.selected.getZ() + 1.5);
        } else if (chartHop == 2 && Math.abs(x - 800.0) < 8.0) {
            chartHop = 3;
            teleportPlayer(client, 7.5, cell.selected.getZ() + 1.5);
        } else if (chartHop == 3 && Math.abs(x - 7.5) < 8.0) {
            chartHop = 4;
            orientWest(client);
            client.options.keyUp.setDown(true);
        } else if (chartHop == 4) {
            orientWest(client);
            client.options.keyUp.setDown(true);
        }
        return false;
    }

    private static void orientWest(Minecraft client) {
        client.player.setYRot(90.0F);
        client.player.yRotO = 90.0F;
        client.player.setYHeadRot(90.0F);
        client.player.setXRot(0.0F);
    }

    private static BlockPos presentation(BlockPos canonical, double referenceX,
            RingGeometry geometry) {
        return new RingCreate610TrackTargetingRelationship(canonical, null)
                .presentationImage(referenceX, geometry).selectedOwner();
    }

    private static BlockPos canonical(RingGeometry geometry, BlockPos source) {
        int x = geometry.wrapBlockX(source.getX());
        return x == source.getX() ? source : new BlockPos(x, source.getY(), source.getZ());
    }

    private static InteractionResult click(Minecraft client, BlockPos position) {
        BlockHitResult hit = new BlockHitResult(
                Vec3.atCenterOf(position), Direction.UP, position, false);
        client.hitResult = hit;
        return client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
    }

    private static void teleportPlayer(Minecraft client, double x, double z) {
        UUID id = client.player.getUUID();
        client.getSingleplayerServer().execute(() -> {
            ServerPlayer player = client.getSingleplayerServer().getPlayerList().getPlayer(id);
            if (player != null) {
                player.teleportTo(client.getSingleplayerServer().overworld(), x, Y + 2.0, z,
                        Set.of(), 0.0F, 20.0F);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            }
        });
    }

    private void runServer(Minecraft client, String label, Consumer<ServerLevel> action) {
        if (serverPending) return;
        serverPending = true;
        client.getSingleplayerServer().execute(() -> {
            try {
                ServerLevel level = client.getSingleplayerServer().overworld();
                action.accept(level);
            } catch (Throwable caught) {
                failure = label + " failed: " + caught;
                RingWorldMod.LOGGER.error("[create-train-targeting-c3] async failure {}", label, caught);
            } finally {
                serverPending = false;
            }
        });
    }

    private Cell cell() {
        return cells.get(cellIndex);
    }

    private void advance(int next) {
        stage = next;
        stageTicks = 0;
    }

    private static boolean finish(Minecraft client, boolean passed, String detail) {
        client.options.keyUp.setDown(false);
        RingWorldMod.LOGGER.info("[create-train-targeting-c3] result={} {}", passed, detail);
        client.stop();
        return true;
    }

    private record Cell(String kind, String name, ResourceLocation itemId,
                        EdgePointType<?> edgePointType, BlockPos selected,
                        BlockPos station, double cameraX) { }
    private record Verification(boolean passed, String detail) { }

    private record CurveOwnerProbe(boolean connected, String summary) { }

    private record CurveCase(String kind, String route, ResourceLocation itemId,
                             EdgePointType<?> edgePointType, BlockPos targetOwner,
                             double cameraX, boolean durable,
                             OverlapProbe overlapProbe) { }

    private enum OverlapProbe {
        NONE("none"),
        STATION_VS_OBSERVER("station-vs-observer"),
        OBSERVER_VS_OBSERVER("observer-vs-observer");

        private final String id;

        OverlapProbe(String id) {
            this.id = id;
        }

        String id() {
            return id;
        }
    }
}
