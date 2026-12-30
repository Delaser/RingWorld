package dev.ringworld.client;

import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.world.*;

/** Client-thread-owned, session-local LOD choice. No server or saved settings are mutated. */
public final class RingClientLodTuning {
    private static RingLodQuality quality = RingLodQuality.MEDIUM;
    private RingClientLodTuning() { }
    public static RingLodQuality quality() { return quality; }
    public static String select(RingLodQuality value) {
        if (value == null) value = RingLodQuality.MEDIUM; // /ringworld lod reset
        if (quality == value) return summary();
        quality = value;
        RingSurfaceTextureRenderer.clear();
        return summary();
    }
    public static void clearSession() {
        quality = RingLodQuality.MEDIUM;
        RingLayerBand.setBandWidth(RingLayerBand.DEFAULT_BAND);
    }
    public static String band(Float width) {
        if (width != null) RingLayerBand.setBandWidth(width);
        return "Two-layer Atlas band " + RingLayerBand.bandWidth() + "x"
                + (quality.usesSplitSurface() ? "" : " (select Medium, High or Ultra to see it)");
    }
    public static RingRenderProfile profile(RingGeometry geometry, double distance) {
        int limit = com.mojang.blaze3d.systems.RenderSystem.maxSupportedTextureSize();
        return quality.profile(geometry, distance, limit);
    }
    /** Retained source adapter signature; saved fidelity no longer controls display. */
    public static RingRenderProfile profile(RingGeometry geometry, double distance, RingAtlasFidelity ignored) {
        return profile(geometry, distance);
    }
    public static String summary() {
        var atlas = ClientRingState.terrainAtlas();
        String target = quality.label() + " Atlas detail targets " + quality.sampleStep()
                + "-block samples and a " + quality.meshStep() + "-block mesh.";
        if (atlas == null) return target;
        if (quality == RingLodQuality.ULTRA) {
            target += atlas.isComplete() && atlas.sampleStep() == 1 && RingUltraCoverage.supported(atlas.geometry())
                    && RingClientPayloadTransport.canSend(dev.ringworld.net.RingUltraRequest.ID)
                    ? " Live voxel detail loads around you." : " Using High until live detail is available.";
        }
        String spacing = atlas.sampleStep() == 1 ? "one block" : atlas.sampleStep() + " blocks";
        return target + " Server sample spacing is " + spacing + "."
                + (atlas.sampleStep() > quality.sampleStep() ? " Finer source detail is unavailable." : "");
    }
}
