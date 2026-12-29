package dev.ringworld.client;

import dev.ringworld.client.render.RingSurfaceTextureRenderer;

/** Loader-neutral teardown for all state owned by one RingWorld client session. */
public final class RingWorldClientSession {
    private RingWorldClientSession() { }

    public static void clear() {
        RingAtmosphereTuning.select(false);
        RingSurfaceTextureRenderer.clear();
        RingClientLodTuning.clearSession();
        RingDistortionTuning.clearSession();
        RingAtlasPerformanceFeedback.clearSession();
        AtlasPregenerationClientState.clear();
        ClientRingState.clear();
    }

    public static boolean isCleared() {
        return !RingAtmosphereTuning.enabled()
                && RingAtlasPerformanceFeedback.sessionCleared()
                && RingDistortionTuning.sessionCleared()
                && RingSurfaceTextureRenderer.sessionCleared()
                && AtlasPregenerationClientState.sessionCleared()
                && ClientRingState.sessionCleared();
    }
}
