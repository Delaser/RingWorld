package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphPacket;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackClientLifecycle;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = TrackGraphPacket.class, remap = false)
public abstract class TrackGraphPacketClientMixin {
    @WrapMethod(method = "handle(Lnet/minecraft/client/player/LocalPlayer;)V",
            require = 1, expect = 1, allow = 1)
    private void ringworld$validateBeforeGraphCreation(
            LocalPlayer player, Operation<Void> original) {
        var forcedGeometry = RingCreate610TrackClientLifecycle.beginForcedPreGeometryPacket();
        try {
            ringworld$validateAndHandle(player, original);
            if (forcedGeometry != null)
                RingCreate610TrackClientLifecycle.observeForcedPendingState();
        } finally {
            if (forcedGeometry != null) forcedGeometry.restore();
        }
    }

    @Unique
    private void ringworld$validateAndHandle(LocalPlayer player, Operation<Void> original) {
        Object self = this;
        if (!(self instanceof RingCreate610TrackPacketAccess packet)) {
            original.call(player);
            return;
        }
        packet.ringworld$validatePacketShape();
        TrackGraphPacket nativePacket = (TrackGraphPacket) self;
        TrackGraph existing = CreateClient.RAILWAYS.trackNetworks.get(nativePacket.graphId);
        packet.ringworld$validatePacketAgainstExistingGraph(existing);
        RingTrackCompatibilitySchema schema = packet.ringworld$packetTrackSchema();
        RingGeometry geometry = ClientRingState.terrainGeometry();
        boolean ready = geometry != null;
        if (RingCreate610TrackClientLifecycle.diagnosticsEnabled()) {
            RingCreate610TrackClientLifecycle.recordPacket(
                    ready, packet.ringworld$packetFullWipe(),
                    packet.ringworld$packetDeletesGraph());
        }
        if (ready) RingCreate610TrackClientLifecycle.schema(geometry).requireCompatible(schema);
        RingCreate610TrackRuntime.withGraphContext(
                schema, ready, () -> {
                    original.call(player);
                    return null;
                });
    }
}
