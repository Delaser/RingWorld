package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import com.simibubi.create.content.trains.track.TrackTargetingClient;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.compat.ClientWorldLifecycle;
import dev.ringworld.client.mixin.CreateWorldScreenInvoker;
import dev.ringworld.platform.neoforge.compat.create610.mixin.RingCreate610MixinPlugin;
import dev.ringworld.world.RingGeometry;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.network.chat.Component;

/** Isolated real-network graph schema/readiness/save/reconnect proof for E1C2. */
public final class RingCreate610TrainGraphClientFixture {
    public static final String ENABLE_PROPERTY = "ringworld.createCompatTrainGraphClient";
    private static final String WORLD_NAME = "RingWorld Create Train Graph C2 Client";
    private static final String MODE = "high";
    private static final int TIMEOUT_TICKS = 2_400;
    private static final RingCreate610TrainGraphClientFixture INSTANCE =
            new RingCreate610TrainGraphClientFixture();

    private boolean worldScreenOpened;
    private boolean worldStarted;
    private boolean serverOperationPending;
    private volatile String asynchronousFailure;
    private volatile RingCreate610TrainGraphFixture.ClientProbeSnapshot serverSnapshot;
    private RingCreate610TrainGraphFixture.ClientProbeSnapshot durableSnapshot;
    private TrackGraph clientIdentity;
    private int stage;
    private int stageTicks;
    private int ticks;
    private boolean reopenRequested;
    private boolean chunkReleaseRequested;
    private volatile boolean chunksReleased;
    private volatile boolean seamChunkTicketsReleased;
    private int postUnloadSettlingTicks;
    private boolean finalServerCheckRequested;
    private volatile boolean finalServerCheckPassed;

    private RingCreate610TrainGraphClientFixture() { }

    public static RingCreate610TrainGraphClientFixture instance() {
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
            RingCreate610TrackClientLifecycle.resetDiagnostics();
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
        if (++ticks > TIMEOUT_TICKS) return finish(client, false, "timeout stage=" + stage);
        if (asynchronousFailure != null)
            return finish(client, false, "server operation: " + asynchronousFailure);
        if (stage == 5 && client.level == null && client.getSingleplayerServer() == null) {
            if (!ClientRingState.sessionCleared()) return true;
            if (!CreateClient.RAILWAYS.trackNetworks.isEmpty())
                return finish(client, false, "Create client graph survived session teardown");
            advance(6);
        }
        if (stage == 6 && client.level == null && client.getSingleplayerServer() == null) {
            if (!reopenRequested) {
                reopenRequested = true;
                client.createWorldOpenFlows().openWorld(WORLD_NAME,
                        () -> finish(client, false, "durable graph reopen cancelled"));
            }
            stageTicks++;
            return true;
        }
        if (client.level == null || client.player == null || client.getSingleplayerServer() == null) {
            stageTicks++;
            return true;
        }
        if (stage == 6) {
            advance(7);
            return true;
        }
        switch (stage) {
            case 0 -> startNativeGraph(client);
            case 1 -> verifyInitialSync(client);
            case 2 -> clearGeometryAndExtend(client);
            case 3 -> verifyPendingIncremental();
            case 4 -> reconcileAndDisconnect(client);
            case 7 -> verifyDurableFullSyncAndRemove(client);
            case 8 -> verifyDeleteAndFinish(client);
            default -> {
                return finish(client, false, "invalid stage=" + stage);
            }
        }
        stageTicks++;
        return true;
    }

    private void startNativeGraph(Minecraft client) {
        if (ClientRingState.geometry() == null || stageTicks < 20) return;
        if (RingCreate610MixinPlugin.appliedClientMixinCount() < 11) return;
        runServer(client, "native placement", level -> {
            RingCreate610TrainGraphFixture.placeClientProbe(level, MODE);
        });
        advance(1);
    }

    private void verifyInitialSync(Minecraft client) {
        if (serverSnapshot == null && stageTicks % 5 == 0) {
            requestSettledSnapshot(client);
            return;
        }
        if (serverSnapshot == null || CreateClient.RAILWAYS.trackNetworks.size() != 1) return;
        TrackGraph graph = CreateClient.RAILWAYS.trackNetworks.get(serverSnapshot.graphId());
        if (graph == null || !verifyClientGraph(graph, true, serverSnapshot.nonzeroWindings())) return;
        var diagnostics = RingCreate610TrackClientLifecycle.diagnostics();
        if (diagnostics.packetsAfterGeometry() == 0) return;
        clientIdentity = graph;
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2-client] initial graph={} nodes={} directed={} winding={} diagnostics={}",
                serverSnapshot.graphId(), serverSnapshot.nodes(), serverSnapshot.directedEdges(),
                serverSnapshot.nonzeroWindings(), diagnostics);
        advance(2);
    }

    private void clearGeometryAndExtend(Minecraft client) {
        RingCreate610TrackClientLifecycle.forceNextPacketThroughPreGeometryState();
        runServer(client, "pre-geometry incremental extension", level -> {
            RingCreate610TrainGraphFixture.extendClientProbe(level, MODE);
        });
        serverSnapshot = null;
        advance(3);
    }

    private void verifyPendingIncremental() {
        if (serverOperationPending) return;
        var diagnostics = RingCreate610TrackClientLifecycle.diagnostics();
        if (diagnostics.packetsBeforeGeometry() == 0
                || diagnostics.forcedPendingObserved() == 0) return;
        Minecraft client = Minecraft.getInstance();
        if (serverSnapshot == null) {
            requestSettledSnapshot(client);
            return;
        }
        TrackGraph graph = CreateClient.RAILWAYS.trackNetworks.get(serverSnapshot.graphId());
        if (graph != clientIdentity || !verifyClientGraph(graph, true, 2)) return;
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2-client] pre-geometry pending sameIdentity=true diagnostics={}",
                diagnostics);
        advance(4);
    }

    private void reconcileAndDisconnect(Minecraft client) {
        TrackGraph graph = CreateClient.RAILWAYS.trackNetworks.get(serverSnapshot.graphId());
        if (graph != clientIdentity || !verifyClientGraph(graph, true, 2)) {
            finish(client, false, "geometry reconciliation did not retain and ready graph identity");
            return;
        }
        var diagnostics = RingCreate610TrackClientLifecycle.diagnostics();
        if (diagnostics.reconciliations() < 2 || diagnostics.clears() < 1
                || diagnostics.forcedPendingObserved() < 1) {
            finish(client, false, "missing clear/reconciliation diagnostics " + diagnostics);
            return;
        }
        durableSnapshot = serverSnapshot;
        if (!chunkReleaseRequested) {
            chunkReleaseRequested = true;
            runServer(client, "release active graph chunks before save", level -> {
                RingCreate610TrainGraphFixture.prepareClientProbeForDurableSave(level);
                chunksReleased = true;
            });
            return;
        }
        if (serverOperationPending || !chunksReleased) return;
        if (!seamChunkTicketsReleased) {
            if (stageTicks % 5 == 0) {
                runServer(client, "await seam force-ticket release before save", level -> {
                    seamChunkTicketsReleased = RingCreate610TrainGraphFixture
                            .clientProbeForceTicketsReleased(level);
                });
            }
            return;
        }
        if (++postUnloadSettlingTicks < 40) return;
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2-client] reconciled sameIdentity=true diagnostics={}",
                diagnostics);
        ClientWorldLifecycle.disconnect(client,
                Component.literal("RingWorld Create train graph C2 durable reload"));
        advance(5);
    }

    private void verifyDurableFullSyncAndRemove(Minecraft client) {
        if (ClientRingState.geometry() == null || CreateClient.RAILWAYS.trackNetworks.size() != 1)
            return;
        TrackGraph graph = CreateClient.RAILWAYS.trackNetworks.get(durableSnapshot.graphId());
        if (graph == null || !verifyClientGraph(graph, true, 2)) return;
        if (graph == clientIdentity) {
            finish(client, false, "client graph Java identity survived level teardown");
            return;
        }
        var diagnostics = RingCreate610TrackClientLifecycle.diagnostics();
        if (diagnostics.fullWipes() == 0) return;
        runServer(client, "durable identity and native cleanup", level -> {
            var reopened = RingCreate610TrainGraphFixture.clientProbeSnapshot(level, MODE);
            if (!reopened.graphId().equals(durableSnapshot.graphId())
                    || !reopened.identity().equals(durableSnapshot.identity())) {
                throw new IllegalStateException(
                        "server graph identity/owners changed across reopen: expected="
                                + durableSnapshot + ", observed=" + reopened);
            }
            RingCreate610TrainGraphFixture.removeClientProbe(level);
        });
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2-client] durable-full-sync graph={} replacementIdentity=true diagnostics={}",
                durableSnapshot.graphId(), diagnostics);
        advance(8);
    }

    private void verifyDeleteAndFinish(Minecraft client) {
        if (serverOperationPending || !CreateClient.RAILWAYS.trackNetworks.isEmpty()) return;
        var diagnostics = RingCreate610TrackClientLifecycle.diagnostics();
        if (diagnostics.deletes() == 0) return;
        if (!finalServerCheckRequested) {
            finalServerCheckRequested = true;
            runServer(client, "final native cleanup", level -> {
                if (!com.simibubi.create.Create.RAILWAYS.trackNetworks.isEmpty()) {
                    finalServerCheckRequested = false;
                    return;
                }
                RingCreate610TrainGraphFixture.releaseClientProbeChunks(level);
                finalServerCheckPassed = true;
            });
            return;
        }
        if (serverOperationPending || !finalServerCheckPassed) {
            if (!serverOperationPending) finalServerCheckRequested = false;
            return;
        }
        RingCreate610BootFixture.ensureAllStrictCommonTargetsTransformed();
        if (TrackTargetingBlockItem.class.getName().isEmpty()
                || TrackTargetingClient.class.getName().isEmpty()) {
            finish(client, false, "targeting client target resolution failed");
            return;
        }
        if (RingCreate610MixinPlugin.appliedServerMixinCount() != RingCreate610MixinPlugin.expectedServerMixinCount()
                || RingCreate610MixinPlugin.appliedClientMixinCount() != RingCreate610MixinPlugin.expectedClientMixinCount()) {
            finish(client, false, "mixin-counts common="
                    + RingCreate610MixinPlugin.appliedServerMixinCount() + " client-list="
                    + RingCreate610MixinPlugin.appliedClientMixinCount());
            return;
        }
        RingWorldMod.LOGGER.info(
                "[create-train-graph-c2-client] PASS full+incremental=atomic "
                        + "before+after-geometry=true reconnect=clean delete-schema=true "
                        + "commonMixins={} clientListMixins={} totalPhysicalClientMixins={} diagnostics={}",
                RingCreate610MixinPlugin.appliedServerMixinCount(), RingCreate610MixinPlugin.appliedClientMixinCount(),
                RingCreate610MixinPlugin.appliedServerMixinCount() + RingCreate610MixinPlugin.appliedClientMixinCount(),
                diagnostics);
        finish(client, true, "C2 client graph lifecycle complete");
    }

    private static boolean verifyClientGraph(
            TrackGraph graph, boolean expectedReady, int expectedNonzeroWindings) {
        if (graph == null) return false;
        RingCreate610TrackGraphAccess access = (RingCreate610TrackGraphAccess) graph;
        if (access.ringworld$trackSchemaOrNull() == null
                || access.ringworld$trackReady() != expectedReady) return false;
        int nonzero = 0;
        Set<TrackEdge> edges = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var location : graph.getNodes()) {
            RingCreate610TrackRuntime.requireCanonical(location, access.ringworld$trackSchemaOrNull());
            TrackNode node = graph.locateNode(location);
            for (TrackEdge edge : graph.getConnectionsFrom(node).values()) {
                if (!edges.add(edge)) return false;
                RingCreate610TrackEdgeAccess edgeAccess = (RingCreate610TrackEdgeAccess) edge;
                if (edgeAccess.ringworld$trackReady() != expectedReady) return false;
                if (edgeAccess.ringworld$xWindingLaps() != 0) nonzero++;
                if (expectedReady) {
                    double length = edge.getLength();
                    if (!Double.isFinite(length) || length <= 0.0 || length >= 32.0)
                        return false;
                }
            }
        }
        return nonzero == expectedNonzeroWindings;
    }

    private void runServer(
            Minecraft client, String label,
            java.util.function.Consumer<net.minecraft.server.level.ServerLevel> operation) {
        if (serverOperationPending) return;
        serverOperationPending = true;
        var server = client.getSingleplayerServer();
        server.execute(() -> {
            try {
                operation.accept(server.overworld());
            } catch (Throwable failure) {
                asynchronousFailure = label + ": " + failure;
                RingWorldMod.LOGGER.error(
                        "[create-train-graph-c2-client] async failure {}", label, failure);
            } finally {
                serverOperationPending = false;
            }
        });
    }

    private void requestSettledSnapshot(Minecraft client) {
        runServer(client, "settled graph snapshot", level -> {
            if (com.simibubi.create.Create.RAILWAYS.trackNetworks.size() == 1) {
                serverSnapshot =
                        RingCreate610TrainGraphFixture.clientProbeSnapshot(level, MODE);
            }
        });
    }

    private void advance(int next) {
        stage = next;
        stageTicks = 0;
    }

    private static boolean finish(Minecraft client, boolean passed, String detail) {
        RingWorldMod.LOGGER.info("[create-train-graph-c2-client] result={} {}", passed, detail);
        client.stop();
        return true;
    }
}
