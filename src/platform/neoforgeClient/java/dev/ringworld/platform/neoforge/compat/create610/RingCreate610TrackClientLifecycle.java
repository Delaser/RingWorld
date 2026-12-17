package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.graph.TrackGraph;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Exact-tuple client graph readiness transitions; loaded only by the optional mixin config. */
public final class RingCreate610TrackClientLifecycle {
    private static final AtomicBoolean CLEAR_WARNING = new AtomicBoolean();
    private static final String DIAGNOSTICS_PROPERTY = "ringworld.createCompatTrainGraphClient";
    private static final AtomicInteger PACKETS_BEFORE_GEOMETRY = new AtomicInteger();
    private static final AtomicInteger PACKETS_AFTER_GEOMETRY = new AtomicInteger();
    private static final AtomicInteger FULL_WIPES = new AtomicInteger();
    private static final AtomicInteger DELETES = new AtomicInteger();
    private static final AtomicInteger RECONCILIATIONS = new AtomicInteger();
    private static final AtomicInteger CLEARS = new AtomicInteger();
    private static final AtomicInteger FORCED_PENDING_OBSERVED = new AtomicInteger();
    private static final AtomicBoolean FORCE_NEXT_PACKET_PRE_GEOMETRY = new AtomicBoolean();

    private RingCreate610TrackClientLifecycle() { }

    public static void reconcile(RingGeometry geometry) {
        RingTrackCompatibilitySchema schema = schema(geometry);
        try {
            for (TrackGraph graph : CreateClient.RAILWAYS.trackNetworks.values())
                ((RingCreate610TrackGraphAccess) graph).ringworld$reconcileTrackReady(schema);
            RingCreate610TrackBlockEntityRegistry.reconcile(geometry);
            if (diagnosticsEnabled()) RECONCILIATIONS.incrementAndGet();
        } catch (RuntimeException | LinkageError failure) {
            markAllPending();
            throw new IllegalStateException(
                    "RingWorld/Create client graph reconciliation failed; all graph owners are pending",
                    failure);
        }
    }

    public static void clearBeforeCoreState() {
        if (diagnosticsEnabled()) CLEARS.incrementAndGet();
        RuntimeException aggregate = null;
        try {
            RingCreate610TrackBlockEntityRegistry.quarantineBeforeGeometryClear();
        } catch (RuntimeException failure) {
            aggregate = failure;
        }
        try {
            markAllPending();
        } catch (RuntimeException | LinkageError failure) {
            if (aggregate != null) failure.addSuppressed(aggregate);
            if (CLEAR_WARNING.compareAndSet(false, true)) {
                RingWorldMod.LOGGER.error(
                        "RingWorld/Create client graph teardown found inconsistent state; core session clear will continue",
                        failure);
            }
            return;
        }
        if (aggregate != null && CLEAR_WARNING.compareAndSet(false, true)) {
            RingWorldMod.LOGGER.error(
                    "RingWorld/Create client track-BE teardown found inconsistent state; core session clear will continue",
                    aggregate);
        }
    }

    public static RingTrackCompatibilitySchema schema(RingGeometry geometry) {
        return new RingTrackCompatibilitySchema(
                RingTrackCompatibilitySchema.CURRENT_SCHEMA_VERSION,
                geometry.circumferenceBlocks(), RingTrackCompatibilitySchema.CREATE_6_0_10);
    }

    public static boolean diagnosticsEnabled() {
        return Boolean.getBoolean(DIAGNOSTICS_PROPERTY);
    }

    public static void resetDiagnostics() {
        PACKETS_BEFORE_GEOMETRY.set(0);
        PACKETS_AFTER_GEOMETRY.set(0);
        FULL_WIPES.set(0);
        DELETES.set(0);
        RECONCILIATIONS.set(0);
        CLEARS.set(0);
        FORCED_PENDING_OBSERVED.set(0);
        FORCE_NEXT_PACKET_PRE_GEOMETRY.set(false);
    }

    public static void recordPacket(
            boolean geometryReady, boolean fullWipe, boolean deletesGraph) {
        (geometryReady ? PACKETS_AFTER_GEOMETRY : PACKETS_BEFORE_GEOMETRY).incrementAndGet();
        if (fullWipe) FULL_WIPES.incrementAndGet();
        if (deletesGraph) DELETES.incrementAndGet();
    }

    public static Diagnostics diagnostics() {
        return new Diagnostics(PACKETS_BEFORE_GEOMETRY.get(), PACKETS_AFTER_GEOMETRY.get(),
                FULL_WIPES.get(), DELETES.get(), RECONCILIATIONS.get(), CLEARS.get(),
                FORCED_PENDING_OBSERVED.get());
    }

    public record Diagnostics(
            int packetsBeforeGeometry, int packetsAfterGeometry, int fullWipes,
            int deletes, int reconciliations, int clears, int forcedPendingObserved) { }

    public static void forceNextPacketThroughPreGeometryState() {
        if (!diagnosticsEnabled())
            throw new IllegalStateException("Create graph diagnostics are not enabled");
        FORCE_NEXT_PACKET_PRE_GEOMETRY.set(true);
    }

    public static ForcedGeometry beginForcedPreGeometryPacket() {
        if (!diagnosticsEnabled() || !FORCE_NEXT_PACKET_PRE_GEOMETRY.compareAndSet(true, false))
            return null;
        RingGeometry geometry = ClientRingState.geometry();
        if (geometry == null)
            throw new IllegalStateException("forced pre-geometry packet lacks live source geometry");
        ForcedGeometry state = new ForcedGeometry(
                geometry, ClientRingState.wallHeightBlocks(), ClientRingState.surfaceReferenceY(),
                ClientRingState.terrainNoiseMapping(), ClientRingState.layoutFingerprint());
        ClientRingState.clear();
        return state;
    }

    public static void observeForcedPendingState() {
        for (TrackGraph graph : CreateClient.RAILWAYS.trackNetworks.values()) {
            if (((RingCreate610TrackGraphAccess) graph).ringworld$trackReady())
                throw new IllegalStateException(
                        "forced pre-geometry packet left a client graph ready");
        }
        FORCED_PENDING_OBSERVED.incrementAndGet();
    }

    public record ForcedGeometry(
            RingGeometry geometry, int wallHeight, int surfaceY, int noiseMapping,
            long layoutFingerprint) {
        public void restore() {
            ClientRingState.set(
                    geometry, wallHeight, surfaceY, noiseMapping, layoutFingerprint);
        }
    }

    private static void markAllPending() {
        RuntimeException aggregate = null;
        for (TrackGraph graph : CreateClient.RAILWAYS.trackNetworks.values()) {
            try {
                ((RingCreate610TrackGraphAccess) graph).ringworld$markTrackPending();
            } catch (RuntimeException failure) {
                if (aggregate == null) aggregate = failure;
                else aggregate.addSuppressed(failure);
            }
        }
        if (aggregate != null) throw aggregate;
    }
}
