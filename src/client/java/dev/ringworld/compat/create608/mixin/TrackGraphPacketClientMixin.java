package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphPacket;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.compat.create608.RingCreate608TrackClientLifecycle;
import dev.ringworld.compat.create608.RingCreate608TrackPacketAccess;
import dev.ringworld.compat.create608.RingCreate608TrackRuntime;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = TrackGraphPacket.class, remap = false)
public abstract class TrackGraphPacketClientMixin {
    @WrapMethod(method = "lambda$handle$0()V",
            require = 1, expect = 1, allow = 1)
    private void ringworld$validateBeforeGraphCreation(
            Operation<Void> original) {
        var forcedGeometry = RingCreate608TrackClientLifecycle.beginForcedPreGeometryPacket();
        try {
            ringworld$validateAndHandle(original);
            if (forcedGeometry != null)
                RingCreate608TrackClientLifecycle.observeForcedPendingState();
        } finally {
            if (forcedGeometry != null) forcedGeometry.restore();
        }
    }

    @Unique
    private void ringworld$validateAndHandle(Operation<Void> original) {
        Object self = this;
        if (!(self instanceof RingCreate608TrackPacketAccess packet)) {
            original.call();
            return;
        }
        packet.ringworld$validatePacketShape();
        TrackGraphPacket nativePacket = (TrackGraphPacket) self;
        TrackGraph existing = CreateClient.RAILWAYS.trackNetworks.get(nativePacket.graphId);
        packet.ringworld$validatePacketAgainstExistingGraph(existing);
        RingTrackCompatibilitySchema schema = packet.ringworld$packetTrackSchema();
        RingGeometry geometry = ClientRingState.terrainGeometry();
        boolean ready = geometry != null;
        if (RingCreate608TrackClientLifecycle.diagnosticsEnabled()) {
            RingCreate608TrackClientLifecycle.recordPacket(
                    ready, packet.ringworld$packetFullWipe(),
                    packet.ringworld$packetDeletesGraph());
        }
        if (ready) RingCreate608TrackClientLifecycle.schema(geometry).requireCompatible(schema);
        RingCreate608TrackRuntime.withGraphContext(
                schema, ready, () -> {
                    original.call();
                    return null;
                });
    }
}
