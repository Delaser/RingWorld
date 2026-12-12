package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphSync;
import com.simibubi.create.content.trains.graph.TrackGraphSyncPacket;
import com.simibubi.create.content.trains.graph.TrackNode;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeDiagnostics;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Finalizes immutable winding ownership before Create hands packets to Netty. */
@Mixin(value = TrackGraphSync.class, remap = false)
public abstract class TrackGraphSyncMixin {
    @Shadow private TrackGraphSyncPacket currentGraphSyncPacket;

    @WrapOperation(method = "edgeAdded(Lcom/simibubi/create/content/trains/graph/TrackGraph;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)V",
            at = @At(value = "INVOKE", target =
                    "Ljava/util/List;add(Ljava/lang/Object;)Z"),
            require = 1, expect = 1, allow = 1)
    private boolean ringworld$captureIncrementalEdgeAtMutation(
            List<Object> nativeEntries, Object encodedEntry,
            Operation<Boolean> original, TrackGraph graph, TrackNode from,
            TrackNode to, TrackEdge edge) {
        if (currentGraphSyncPacket == null)
            throw new IllegalStateException(
                    "Create edge mutation has no current graph packet");
        boolean added = original.call(nativeEntries, encodedEntry);
        if (!added)
            throw new IllegalStateException(
                    "Create graph sync rejected its encoded edge list insertion");
        ((RingCreate610TrackPacketAccess) (Object) currentGraphSyncPacket)
                .ringworld$captureIncrementalDirectedEdge(
                        encodedEntry, graph, from, to, edge);
        return true;
    }

    @ModifyArg(method = "flushGraphPacket(Ljava/util/UUID;I)V", index = 0,
            at = @At(value = "INVOKE", target =
                    "Ljava/util/List;add(Ljava/lang/Object;)Z"),
            require = 1, expect = 1, allow = 1)
    private Object ringworld$freezeIncrementalWhenQueued(Object queuedPacket) {
        if (!(queuedPacket instanceof TrackGraphSyncPacket packet))
            throw new IllegalStateException(
                    "Create graph sync queue received an unexpected packet type");
        RingCreate610TrackPacketAccess access =
                (RingCreate610TrackPacketAccess) (Object) packet;
        access.ringworld$freezeCapturedDirectedEdges();
        return queuedPacket;
    }

    @ModifyArg(method = "serverTick()V", index = 0,
            at = @At(value = "INVOKE", target =
                    "Lnet/createmod/catnip/platform/services/NetworkHelper;"
                            + "sendToAllClients(Lnet/minecraft/network/protocol/common/custom/"
                            + "CustomPacketPayload;)V"),
            require = 1, expect = 1, allow = 1)
    private CustomPacketPayload ringworld$freezeIncrementalBeforeSend(
            CustomPacketPayload payload) {
        // Exact bytecode preflight proves this sole call consumes
        // currentGraphSyncPacket. Keep the cast through Object so the
        // compile-only adapter does not need Catnip's payload base class.
        TrackGraphSyncPacket packet = (TrackGraphSyncPacket) (Object) payload;
        RingCreate610TrackPacketAccess access =
                (RingCreate610TrackPacketAccess) (Object) packet;
        access.ringworld$validatePacketShape();
        RingCreate610TrackPacketFreezeDiagnostics.verifyManagerIndependence(packet);
        return payload;
    }

    @Inject(method = "flushAndCreateNew(Lcom/simibubi/create/content/trains/graph/TrackGraph;"
                    + "Lnet/minecraft/server/level/ServerPlayer;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;)"
                    + "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;",
            at = @At(value = "INVOKE", target =
                    "Lnet/createmod/catnip/platform/services/NetworkHelper;"
                            + "sendToClient(Lnet/minecraft/server/level/ServerPlayer;"
                            + "Lnet/minecraft/network/protocol/common/custom/"
                            + "CustomPacketPayload;)V"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$freezeFullSyncBeforeSend(
            TrackGraph graph,
            ServerPlayer player,
            TrackGraphSyncPacket packet,
            CallbackInfoReturnable<TrackGraphSyncPacket> cir) {
        ((RingCreate610TrackPacketAccess) (Object) packet)
                .ringworld$freezeDirectedEdges(graph);
    }
}
