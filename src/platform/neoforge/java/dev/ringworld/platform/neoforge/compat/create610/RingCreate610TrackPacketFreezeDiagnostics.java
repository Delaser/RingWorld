package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphSyncPacket;
import dev.ringworld.RingWorldMod;
import io.netty.buffer.Unpooled;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.FriendlyByteBuf;

/** Property-gated exact-runtime proof that a frozen packet no longer needs its manager owner. */
public final class RingCreate610TrackPacketFreezeDiagnostics {
    public static final String PROPERTY = "ringworld.createCompatTrainPacketFreezeProbe";
    private static final boolean ENABLED = Boolean.getBoolean(PROPERTY);
    private static final AtomicBoolean PROBED = new AtomicBoolean();

    private RingCreate610TrackPacketFreezeDiagnostics() { }

    public static void verifyManagerIndependence(TrackGraphSyncPacket packet) {
        if (!ENABLED || packet.packetDeletesGraph
                || !PROBED.compareAndSet(false, true)) return;
        RingCreate610TrackPacketAccess access =
                (RingCreate610TrackPacketAccess) (Object) packet;
        if (access.ringworld$packetDirectedEdges().isEmpty()) {
            PROBED.set(false);
            return;
        }

        byte[] baseline = encode(packet);
        TrackGraph prior = Create.RAILWAYS.trackNetworks.get(packet.graphId);
        TrackGraph replacement = new TrackGraph(packet.graphId);
        try {
            if (prior != null
                    && !Create.RAILWAYS.trackNetworks.remove(packet.graphId, prior)) {
                throw new IllegalStateException(
                        "packet freeze probe could not remove the current manager generation");
            }
            byte[] absent = encode(packet);
            Create.RAILWAYS.trackNetworks.put(packet.graphId, replacement);
            byte[] replaced = encode(packet);
            if (!Arrays.equals(baseline, absent) || !Arrays.equals(baseline, replaced))
                throw new IllegalStateException(
                        "frozen Create graph packet bytes depend on live manager ownership");
            var snapshot = access.ringworld$packetFreezeSnapshotOrNull();
            RingWorldMod.LOGGER.info(
                    "[create-train-packet-freeze] PASS managerAbsent=true replacement=true "
                            + "bytesStable={} graph={} frozenOwnerIdentity={} "
                            + "sendOwnerPresent={} edges={}",
                    baseline.length, packet.graphId,
                    snapshot == null ? 0 : snapshot.ownerIdentity(), prior != null,
                    access.ringworld$packetDirectedEdges().size());
        } finally {
            if (prior == null) Create.RAILWAYS.trackNetworks.remove(packet.graphId, replacement);
            else Create.RAILWAYS.trackNetworks.put(packet.graphId, prior);
        }
    }

    private static byte[] encode(Object packet) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.getClass().getMethod("write", FriendlyByteBuf.class).invoke(packet, buffer);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.getBytes(buffer.readerIndex(), bytes);
            return bytes;
        } catch (ReflectiveOperationException exception) {
            Throwable cause = exception instanceof InvocationTargetException invocation
                    ? invocation.getCause() : exception;
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException(
                    "qualified Create packet diagnostic encode failed", cause);
        } finally {
            buffer.release();
        }
    }
}
