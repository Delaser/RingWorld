package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.compat.ClientWorldLifecycle;
import dev.ringworld.client.mixin.CreateWorldScreenInvoker;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.network.chat.Component;

/** Physical-client C3 intersection, sync, durable-reopen, and cleanup probe. */
public final class RingCreate610TrainInfrastructureClientFixture {
    public static final String ENABLE_PROPERTY =
            "ringworld.createCompatTrainInfrastructureClient";
    private static final String WORLD_NAME = "RingWorld Create Train Infrastructure C3";
    private static final int TIMEOUT_TICKS = 2_800;
    private static final int CLIENT_SYNC_DEADLINE_TICKS = 200;
    private static final RingCreate610TrainInfrastructureClientFixture INSTANCE =
            new RingCreate610TrainInfrastructureClientFixture();

    private boolean worldScreenOpened;
    private boolean worldStarted;
    private boolean serverPending;
    private volatile String failure;
    private volatile RingCreate610TrainInfrastructureFixture.Snapshot serverSnapshot;
    private RingCreate610TrainInfrastructureFixture.Snapshot durableSnapshot;
    private int stage;
    private int stageTicks;
    private int ticks;
    private boolean reopenRequested;
    private boolean cleanupRequested;

    private RingCreate610TrainInfrastructureClientFixture() { }

    public static RingCreate610TrainInfrastructureClientFixture instance() {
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
        if (++ticks > TIMEOUT_TICKS) return finish(client, false, "timeout stage=" + stage);
        if (failure != null) return finish(client, false, failure);
        if (stage == 2 && client.level == null && client.getSingleplayerServer() == null) {
            if (!ClientRingState.sessionCleared() || !CreateClient.RAILWAYS.trackNetworks.isEmpty())
                return true;
            if (!reopenRequested) {
                reopenRequested = true;
                client.createWorldOpenFlows().openWorld(WORLD_NAME,
                        () -> finish(client, false, "durable intersection reopen cancelled"));
            }
            stageTicks++;
            return true;
        }
        if (client.level == null || client.player == null || client.getSingleplayerServer() == null
                || ClientRingState.geometry() == null) {
            stageTicks++;
            return true;
        }
        try {
            switch (stage) {
                case 0 -> prepareIntersections(client);
                case 1 -> verifyInitialAndDisconnect(client);
                case 2 -> verifyDurableAndCleanup(client);
                default -> { return finish(client, false, "invalid stage=" + stage); }
            }
        } catch (Throwable caught) {
            return finish(client, false, "fixture failure: " + caught);
        }
        stageTicks++;
        return true;
    }

    private void prepareIntersections(Minecraft client) {
        if (stageTicks < 30 || serverPending) return;
        runServer(client, "prepare native intersections",
                RingCreate610TrainInfrastructureFixture::prepareIntersections);
        advance(1);
    }

    private void verifyInitialAndDisconnect(Minecraft client) {
        if (serverPending || stageTicks < 80) return;
        if (serverSnapshot == null) {
            runServer(client, "snapshot settled intersections", level ->
                    serverSnapshot = RingCreate610TrainInfrastructureFixture
                            .settledSnapshotOrNull(level));
            return;
        }
        if (!clientSnapshotMatches(serverSnapshot)) {
            if (stageTicks < CLIENT_SYNC_DEADLINE_TICKS) return;
            requireClientSnapshot(serverSnapshot);
        }
        durableSnapshot = serverSnapshot;
        RingWorldMod.LOGGER.info(
                "[create-train-infrastructure-c3] intersections PASS phase=initial {}",
                serverSnapshot);
        ClientWorldLifecycle.disconnect(client,
                Component.literal("RingWorld Create C3 intersection durable reopen"));
        advance(2);
    }

    private void verifyDurableAndCleanup(Minecraft client) {
        if (!reopenRequested || serverPending || stageTicks < 80) return;
        if (cleanupRequested) {
            if (!CreateClient.RAILWAYS.trackNetworks.isEmpty()) return;
            finish(client, true,
                    "normalHighLowIntersections=PASS durableReopen=true cleanup=true");
            return;
        }
        if (serverSnapshot == durableSnapshot) serverSnapshot = null;
        if (serverSnapshot == null) {
            runServer(client, "verify durable intersections", level ->
                    serverSnapshot = RingCreate610TrainInfrastructureFixture.snapshot(level));
            return;
        }
        if (!durablyMatches(serverSnapshot, durableSnapshot))
            throw new IllegalStateException("intersection save/reopen identity changed\nexpected="
                    + durableSnapshot + "\nobserved=" + serverSnapshot);
        if (!serverSnapshot.intersectionSignature().equals(
                durableSnapshot.intersectionSignature())) {
            RingWorldMod.LOGGER.info(
                    "[create-train-infrastructure-c3] native intersection records "
                            + "regenerated with equivalent physical geometry");
        }
        if (!clientSnapshotMatches(serverSnapshot)) {
            if (stageTicks < CLIENT_SYNC_DEADLINE_TICKS) return;
            requireClientSnapshot(serverSnapshot);
        }
        RingWorldMod.LOGGER.info(
                "[create-train-infrastructure-c3] intersections PASS phase=reopen {}",
                serverSnapshot);
        cleanupRequested = true;
        runServer(client, "cleanup intersections", level ->
                RingCreate610TrainInfrastructureFixture.cleanup(level));
    }

    private static void requireClientSnapshot(
            RingCreate610TrainInfrastructureFixture.Snapshot expected) {
        ClientSnapshot observed = clientSnapshot();
        if (!observed.matches(expected)) {
            throw new IllegalStateException("client intersection sync mismatch expected=" + expected
                    + " observed=" + observed);
        }
    }

    private static boolean clientSnapshotMatches(
            RingCreate610TrainInfrastructureFixture.Snapshot expected) {
        return clientSnapshot().matches(expected);
    }

    private static boolean durablyMatches(
            RingCreate610TrainInfrastructureFixture.Snapshot observed,
            RingCreate610TrainInfrastructureFixture.Snapshot expected) {
        return observed.graphs() == expected.graphs()
                && observed.nodes() == expected.nodes()
                && observed.directedEdges() == expected.directedEdges()
                && observed.curvedDirectedEdges() == expected.curvedDirectedEdges()
                && observed.intersectionRecords() == expected.intersectionRecords()
                && observed.physicalIntersections() == expected.physicalIntersections()
                && observed.graphIds().equals(expected.graphIds())
                && observed.edgeSignature().equals(expected.edgeSignature())
                && observed.durableIntersectionSignature().equals(
                        expected.durableIntersectionSignature());
    }

    private static ClientSnapshot clientSnapshot() {
        int nodes = 0;
        int directed = 0;
        int curves = 0;
        Set<TrackEdge> identities = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<String> graphIds = new HashSet<>();
        for (var entry : CreateClient.RAILWAYS.trackNetworks.entrySet()) {
            graphIds.add(entry.getKey().toString());
            TrackGraph graph = entry.getValue();
            RingCreate610TrackGraphAccess access = (RingCreate610TrackGraphAccess) graph;
            if (!access.ringworld$trackReady())
                throw new IllegalStateException("client intersection graph is pending");
            nodes += graph.getNodes().size();
            for (var location : graph.getNodes()) {
                TrackNode from = graph.locateNode(location);
                for (TrackEdge edge : graph.getConnectionsFrom(from).values()) {
                    if (!identities.add(edge))
                        throw new IllegalStateException("client directed edge repeats");
                    directed++;
                    if (edge.isTurn()) curves++;
                }
            }
        }
        return new ClientSnapshot(CreateClient.RAILWAYS.trackNetworks.size(), nodes,
                directed, curves, Set.copyOf(graphIds));
    }

    private record ClientSnapshot(
            int graphs, int nodes, int directedEdges, int curvedDirectedEdges,
            Set<String> graphIds) {
        private boolean matches(RingCreate610TrainInfrastructureFixture.Snapshot expected) {
            return graphs == expected.graphs() && nodes == expected.nodes()
                    && directedEdges == expected.directedEdges()
                    && curvedDirectedEdges == expected.curvedDirectedEdges()
                    && graphIds.equals(Set.of(expected.graphIds().split(",")));
        }
    }

    private void runServer(Minecraft client, String label,
            java.util.function.Consumer<net.minecraft.server.level.ServerLevel> operation) {
        if (serverPending) return;
        var server = client.getSingleplayerServer();
        if (server == null) return;
        serverPending = true;
        server.execute(() -> {
            try {
                operation.accept(server.overworld());
            } catch (Throwable caught) {
                failure = label + ": " + caught;
                RingWorldMod.LOGGER.error(
                        "[create-train-infrastructure-c3] async failure {}", label, caught);
            } finally {
                serverPending = false;
            }
        });
    }

    private void advance(int next) {
        stage = next;
        stageTicks = 0;
    }

    private static boolean finish(Minecraft client, boolean passed, String detail) {
        RingWorldMod.LOGGER.info(
                "[create-train-infrastructure-c3] result={} {}", passed, detail);
        client.stop();
        return true;
    }
}
