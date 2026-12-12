package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.simibubi.create.content.trains.GlobalRailwayManager;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphSyncPacket;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = TrackGraphSyncPacket.class, remap = false)
public abstract class TrackGraphSyncPacketClientMixin {
    @WrapMethod(method = "handle(Lcom/simibubi/create/content/trains/GlobalRailwayManager;"
            + "Lcom/simibubi/create/content/trains/graph/TrackGraph;)V",
            require = 1, expect = 1, allow = 1)
    private void ringworld$applyAtomicDirectedEdges(
            GlobalRailwayManager manager, TrackGraph graph, Operation<Void> original) {
        RingCreate610TrackPacketAccess packet = (RingCreate610TrackPacketAccess) this;
        var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
        if (context == null)
            throw new IllegalStateException("Create graph packet handle lacks RingWorld context");
        packet.ringworld$packetTrackSchema().requireCompatible(context.schema());
        ((RingCreate610TrackGraphAccess) graph).ringworld$initializeTrackSchema(
                context.schema(), context.ready());
        RingCreate610TrackRuntime.withPacketEdgeConstruction(
                context.schema(), context.ready(), packet.ringworld$packetDirectedEdges(), () -> {
                    original.call(manager, graph);
                    return null;
                });
    }
}
