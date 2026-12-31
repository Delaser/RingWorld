package dev.ringworld.client;

import dev.ringworld.net.RingSettingsPayload;
import dev.ringworld.net.RingSettingsAckPayload;
import dev.ringworld.net.RingSettingsHandshake;
import dev.ringworld.net.RingSkyProfilePayload;
import dev.ringworld.net.RingAtlasPregenerationControlPayload;
import dev.ringworld.net.RingAtlasPregenerationStatusPayload;
import dev.ringworld.net.RingAtlasPregenerationStatusRequestPayload;
import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainAtlasRequestPayload;
import dev.ringworld.net.RingTerrainAtlasRevisionPayload;
import dev.ringworld.net.RingTerrainAtlasTilePayload;
import dev.ringworld.net.RingTerrainPreviewPayload;
import dev.ringworld.world.RingGeometry;
import net.minecraft.network.chat.Component;
import dev.ringworld.net.RingPayload;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;

public final class RingClientPlay {
    private RingClientPlay() { }

    public interface Receivers {
        <T extends RingPayload> void register(RingPayload.Type<T> type, BiConsumer<T, Minecraft> handler);
    }

    public static void register(Receivers receivers, Runnable clearSession) {
        receivers.register(RingSettingsPayload.ID, (payload, client) -> {
                    if (payload.formatVersion() != dev.ringworld.world.RingWorldSettings.FORMAT_VERSION) {
                        var handler = client.getConnection();
                        if (handler != null) {
                            handler.getConnection().disconnect(Component.literal(
                                    "Incompatible RingWorld format: server=" + payload.formatVersion()
                                            + ", client=" + dev.ringworld.world.RingWorldSettings.FORMAT_VERSION));
                        }
                        return;
                    }
                    // A SkyRenderer instance survives the trip back through
                    // the menus. Destroy the previous world's static GPU ring
                    // before installing another session, even when both worlds
                    // happen to use identical dimensions.
                    if (!RingSettingsHandshake.hasMatchingPayloadFingerprint(payload)) {
                        var handler = client.getConnection();
                        if (handler != null) {
                            handler.getConnection().disconnect(Component.literal(
                                    "RingWorld layout fingerprint mismatch."));
                        }
                        return;
                    }
                    long fingerprint = RingSettingsHandshake.fingerprintFor(payload);
                    if (!RingClientPayloadTransport.canSend(dev.ringworld.net.RingBuildingControlPayload.ID)
                            || !RingClientPayloadTransport.canSend(RingSettingsAckPayload.ID)
                            || !RingClientPayloadTransport.canSend(RingTerrainAtlasRequestPayload.ID)
                            || !RingClientPayloadTransport.canSend(RingAtlasPregenerationStatusRequestPayload.ID)
                            || !RingClientPayloadTransport.canSend(RingAtlasPregenerationControlPayload.ID)) {
                        var handler = client.getConnection();
                        if (handler != null) {
                            handler.getConnection().disconnect(Component.literal(
                                    "Server RingWorld feature channels are missing or out of date."));
                        }
                        return;
                    }
                    clearSession.run();
                    ClientRingState.set(
                            new RingGeometry(payload.width(), payload.circumference()),
                            payload.wallHeight(), payload.surfaceReferenceY(),
                            payload.terrainNoiseMapping(), payload.wallStyle(), payload.skyProfile(),
                            payload.generationSettings(), payload.seed(),
                            payload.formatVersion(), fingerprint);
                    ClientRingState.configureNether(payload.torus());
                    RingClientPayloadTransport.send(RingSettingsHandshake.acknowledgementFor(payload));
                });
        receivers.register(dev.ringworld.net.RingBuildingSettingsPayload.ID,
                (payload, client) -> ClientRingState.setBuildingSettings(payload));
        receivers.register(RingSkyProfilePayload.ID, (payload, client) -> {
                    try {
                        ClientRingState.setSkyProfile(payload.profile());
                    } catch (IllegalArgumentException exception) {
                        var handler = client.getConnection();
                        if (handler != null) {
                            handler.getConnection().disconnect(Component.literal(
                                    "Invalid RingWorld sky profile from server."));
                        }
                    }
                });
        receivers.register(RingTerrainAtlasMetadataPayload.ID, (payload, client) -> {
                    ClientRingState.installTerrainAtlas(payload, cacheComplete -> {
                        // This short-lived capture validates live object/terrain
                        // alignment and intentionally does not download the LOD
                        // atlas while its two frames are settling.
                        if (Boolean.getBoolean(CurvedObjectCaptureClient.ENABLE_PROPERTY)) return;
                        if (!RingClientPayloadTransport.canSend(RingTerrainAtlasRequestPayload.ID)) {
                            var handler = client.getConnection();
                            if (handler != null) {
                                handler.getConnection().disconnect(Component.literal(
                                        "Server RingWorld terrain-atlas protocol is missing or out of date."));
                            }
                            return;
                        }
                        RingClientPayloadTransport.send(new RingTerrainAtlasRequestPayload(
                                payload.worldHash(), ClientRingState.terrainAtlasDurableRevision(), cacheComplete,
                                ClientRingState.terrainAtlas().contentFingerprint()));
                    });
                });
        receivers.register(dev.ringworld.net.RingAtlasResumeResult.ID, (payload, client) ->
                ClientRingState.applyAtlasResume(payload));
        receivers.register(dev.ringworld.net.RingAtlasBatchPayload.ID, (payload, client) ->
                ClientRingState.applyAtlasBatch(payload));
        receivers.register(dev.ringworld.net.RingUltraPayload.ID, (payload, client) ->
                dev.ringworld.client.render.RingUltraClient.receive(payload));
        receivers.register(RingTerrainAtlasTilePayload.ID, (payload, client) ->
                ClientRingState.applyTerrainAtlasTile(
                        payload.worldHash(), payload.tileX(), payload.tileZ(), payload.data()));
        receivers.register(RingTerrainAtlasRevisionPayload.ID, (payload, client) ->
                ClientRingState.commitTerrainAtlasRevision(payload.worldHash(), payload.revision()));
        receivers.register(RingTerrainPreviewPayload.ID, (payload, client) ->
                ClientRingState.installTerrainPreview(payload));
        receivers.register(RingAtlasPregenerationStatusPayload.ID, (payload, client) ->
                AtlasPregenerationClientState.install(client, payload));
    }
}
